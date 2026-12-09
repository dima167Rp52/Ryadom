import math
import os
from contextlib import asynccontextmanager
from typing import Annotated

from fastapi import Depends, FastAPI, HTTPException, status
from fastapi.middleware.cors import CORSMiddleware
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from sqlalchemy import or_
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from .database import Base, engine, get_db
from .models import ChatMessage, HelpRequest, Notification, Offer, User
from .schemas import (
    LoginInput,
    MessageCreate,
    MessageOutput,
    NearbySearch,
    NotificationOutput,
    OfferOutput,
    RegisterInput,
    RequestCreate,
    RequestOutput,
    TokenOutput,
    UserOutput,
)
from .security import create_access_token, decode_access_token, hash_password, verify_password


def distance_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    """Great-circle distance between two latitude/longitude points."""
    radius = 6371.0088
    p1, p2 = math.radians(lat1), math.radians(lat2)
    delta_p = math.radians(lat2 - lat1)
    delta_l = math.radians(lon2 - lon1)
    value = (
        math.sin(delta_p / 2) ** 2
        + math.cos(p1) * math.cos(p2) * math.sin(delta_l / 2) ** 2
    )
    return radius * 2 * math.atan2(math.sqrt(value), math.sqrt(max(0.0, 1.0 - value)))


@asynccontextmanager
async def lifespan(_: FastAPI):
    Base.metadata.create_all(bind=engine)
    yield


app = FastAPI(
    title="Ryadom API",
    description="API for nearby help requests, offers, private chats and in-app notifications.",
    version="0.1.0",
    lifespan=lifespan,
)

origins = [
    item.strip()
    for item in os.getenv("CORS_ORIGINS", "http://localhost:3000").split(",")
    if item.strip()
]
app.add_middleware(
    CORSMiddleware,
    allow_origins=origins,
    allow_credentials=False,
    allow_methods=["GET", "POST", "PATCH"],
    allow_headers=["Authorization", "Content-Type"],
)

bearer = HTTPBearer(auto_error=False)
DbSession = Annotated[Session, Depends(get_db)]


def get_current_user(
    credentials: HTTPAuthorizationCredentials | None = Depends(bearer),
    db: Session = Depends(get_db),
) -> User:
    if credentials is None:
        raise HTTPException(status_code=401, detail="Authentication required.")
    user_id = decode_access_token(credentials.credentials)
    user = db.get(User, user_id) if user_id else None
    if user is None:
        raise HTTPException(status_code=401, detail="Invalid or expired access token.")
    return user


CurrentUser = Annotated[User, Depends(get_current_user)]


def request_output(
    item: HelpRequest,
    owner: User,
    current_user: User,
    distance: float | None = None,
    show_location_note: bool = False,
) -> RequestOutput:
    # Public map coordinates are deliberately coarse. Exact coordinates remain server-side.
    # A private landmark is visible only to the owner and users who offered help.
    return RequestOutput(
        id=item.id,
        title=item.title,
        description=item.description,
        category=item.category,
        approximate_latitude=round(item.latitude, 3),
        approximate_longitude=round(item.longitude, 3),
        distance_km=round(distance, 1) if distance is not None else None,
        public_location_note=(
            item.public_location_note
            if item.owner_id == current_user.id or show_location_note
            else None
        ),
        status=item.status,
        owner_name=owner.display_name,
        is_mine=item.owner_id == current_user.id,
        created_at=item.created_at,
    )


def require_offer_participant(offer: Offer, request_item: HelpRequest, user: User) -> None:
    if user.id not in {offer.helper_id, request_item.owner_id}:
        raise HTTPException(status_code=403, detail="This conversation is private.")


def user_has_offer(db: Session, request_id: str, user_id: str) -> bool:
    return db.query(Offer.id).filter(
        Offer.request_id == request_id,
        Offer.helper_id == user_id,
    ).first() is not None


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok", "service": "Ryadom API"}


@app.post("/auth/register", response_model=TokenOutput, status_code=status.HTTP_201_CREATED)
def register(payload: RegisterInput, db: DbSession) -> TokenOutput:
    email = payload.email.strip().lower()
    if "@" not in email or " " in email:
        raise HTTPException(status_code=422, detail="Enter a valid email address.")
    user = User(
        email=email,
        display_name=payload.display_name.strip(),
        password_hash=hash_password(payload.password),
    )
    db.add(user)
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        raise HTTPException(status_code=409, detail="An account with this email already exists.")
    db.refresh(user)
    return TokenOutput(access_token=create_access_token(user.id), user=UserOutput.model_validate(user))


@app.post("/auth/login", response_model=TokenOutput)
def login(payload: LoginInput, db: DbSession) -> TokenOutput:
    user = db.query(User).filter(User.email == payload.email.strip().lower()).first()
    if user is None or not verify_password(payload.password, user.password_hash):
        raise HTTPException(status_code=401, detail="Email or password is incorrect.")
    return TokenOutput(access_token=create_access_token(user.id), user=UserOutput.model_validate(user))


@app.get("/users/me", response_model=UserOutput)
def get_me(user: CurrentUser) -> UserOutput:
    return UserOutput.model_validate(user)


@app.post("/requests", response_model=RequestOutput, status_code=status.HTTP_201_CREATED)
def create_request(payload: RequestCreate, user: CurrentUser, db: DbSession) -> RequestOutput:
    allowed_categories = {"daily", "tech", "moving", "other"}
    category = payload.category.strip().lower()
    if category not in allowed_categories:
        raise HTTPException(status_code=422, detail="Unsupported request category.")
    item = HelpRequest(
        owner_id=user.id,
        title=payload.title.strip(),
        description=payload.description.strip(),
        category=category,
        latitude=payload.latitude,
        longitude=payload.longitude,
        public_location_note=payload.public_location_note.strip() if payload.public_location_note else None,
    )
    db.add(item)
    db.commit()
    db.refresh(item)
    return request_output(item, user, user)


@app.post("/requests/nearby", response_model=list[RequestOutput])
def nearby_requests(payload: NearbySearch, user: CurrentUser, db: DbSession) -> list[RequestOutput]:
    lat_delta = payload.radius_km / 110.574
    cosine = max(abs(math.cos(math.radians(payload.latitude))), 0.01)
    lon_delta = min(180.0, payload.radius_km / (111.320 * cosine))
    query = db.query(HelpRequest).filter(
        HelpRequest.status.in_(["open", "has_offers"]),
        HelpRequest.latitude.between(
            max(-90.0, payload.latitude - lat_delta),
            min(90.0, payload.latitude + lat_delta),
        ),
    )
    west, east = payload.longitude - lon_delta, payload.longitude + lon_delta
    if west >= -180 and east <= 180:
        query = query.filter(HelpRequest.longitude.between(west, east))
    elif west < -180:
        query = query.filter(or_(HelpRequest.longitude >= west + 360, HelpRequest.longitude <= east))
    elif east > 180:
        query = query.filter(or_(HelpRequest.longitude >= west, HelpRequest.longitude <= east - 360))

    results: list[tuple[float, RequestOutput]] = []
    for item in query.order_by(HelpRequest.created_at.desc()).limit(250).all():
        distance = distance_km(payload.latitude, payload.longitude, item.latitude, item.longitude)
        if distance <= payload.radius_km:
            owner = db.get(User, item.owner_id)
            if owner is not None:
                results.append((
                    distance,
                    request_output(
                        item,
                        owner,
                        user,
                        distance,
                        show_location_note=user_has_offer(db, item.id, user.id),
                    ),
                ))
    results.sort(key=lambda pair: pair[0])
    return [entry for _, entry in results[:100]]


@app.get("/requests/{request_id}", response_model=RequestOutput)
def get_request(request_id: str, user: CurrentUser, db: DbSession) -> RequestOutput:
    item = db.get(HelpRequest, request_id)
    if item is None:
        raise HTTPException(status_code=404, detail="Request not found.")
    owner = db.get(User, item.owner_id)
    if owner is None:
        raise HTTPException(status_code=404, detail="Request owner not found.")
    return request_output(
        item,
        owner,
        user,
        show_location_note=user_has_offer(db, item.id, user.id),
    )


@app.post("/requests/{request_id}/offers", response_model=OfferOutput, status_code=status.HTTP_201_CREATED)
def create_offer(request_id: str, user: CurrentUser, db: DbSession) -> OfferOutput:
    item = db.get(HelpRequest, request_id)
    if item is None:
        raise HTTPException(status_code=404, detail="Request not found.")
    if item.owner_id == user.id:
        raise HTTPException(status_code=400, detail="You cannot offer help on your own request.")
    if item.status in {"completed", "closed"}:
        raise HTTPException(status_code=409, detail="This request is no longer active.")

    existing = db.query(Offer).filter(
        Offer.request_id == item.id,
        Offer.helper_id == user.id,
    ).first()
    if existing is not None:
        return OfferOutput(
            id=existing.id,
            request_id=existing.request_id,
            helper_id=existing.helper_id,
            helper_name=user.display_name,
            created_at=existing.created_at,
        )

    offer = Offer(request_id=item.id, helper_id=user.id)
    db.add(offer)
    item.status = "has_offers"
    db.add(Notification(
        user_id=item.owner_id,
        request_id=item.id,
        kind="new_offer",
        title="Кто-то откликнулся на вашу просьбу",
        body=f"{user.display_name} готов(а) помочь. Можно уточнить детали в чате.",
    ))
    db.commit()
    db.refresh(offer)
    return OfferOutput(
        id=offer.id,
        request_id=offer.request_id,
        helper_id=offer.helper_id,
        helper_name=user.display_name,
        created_at=offer.created_at,
    )


@app.get("/requests/{request_id}/offers", response_model=list[OfferOutput])
def list_offers(request_id: str, user: CurrentUser, db: DbSession) -> list[OfferOutput]:
    item = db.get(HelpRequest, request_id)
    if item is None:
        raise HTTPException(status_code=404, detail="Request not found.")
    if item.owner_id != user.id:
        raise HTTPException(status_code=403, detail="Only the request owner can view all offers.")
    offers = db.query(Offer).filter(
        Offer.request_id == item.id
    ).order_by(Offer.created_at.asc()).all()
    output = []
    for offer in offers:
        helper = db.get(User, offer.helper_id)
        output.append(OfferOutput(
            id=offer.id,
            request_id=offer.request_id,
            helper_id=offer.helper_id,
            helper_name=helper.display_name if helper else None,
            created_at=offer.created_at,
        ))
    return output


@app.get("/offers/{offer_id}/messages", response_model=list[MessageOutput])
def list_messages(offer_id: str, user: CurrentUser, db: DbSession) -> list[MessageOutput]:
    offer = db.get(Offer, offer_id)
    if offer is None:
        raise HTTPException(status_code=404, detail="Conversation not found.")
    item = db.get(HelpRequest, offer.request_id)
    if item is None:
        raise HTTPException(status_code=404, detail="Request not found.")
    require_offer_participant(offer, item, user)

    messages = db.query(ChatMessage).filter(
        ChatMessage.offer_id == offer.id
    ).order_by(ChatMessage.created_at.asc()).limit(200).all()
    output = []
    for message in messages:
        sender = db.get(User, message.sender_id)
        output.append(MessageOutput(
            id=message.id,
            offer_id=message.offer_id,
            sender_id=message.sender_id,
            sender_name=sender.display_name if sender else "Ryadom",
            text=message.text,
            created_at=message.created_at,
        ))
    return output


@app.post("/offers/{offer_id}/messages", response_model=MessageOutput, status_code=status.HTTP_201_CREATED)
def send_message(offer_id: str, payload: MessageCreate, user: CurrentUser, db: DbSession) -> MessageOutput:
    offer = db.get(Offer, offer_id)
    if offer is None:
        raise HTTPException(status_code=404, detail="Conversation not found.")
    item = db.get(HelpRequest, offer.request_id)
    if item is None:
        raise HTTPException(status_code=404, detail="Request not found.")
    require_offer_participant(offer, item, user)

    message = ChatMessage(offer_id=offer.id, sender_id=user.id, text=payload.text.strip())
    db.add(message)
    recipient_id = item.owner_id if user.id == offer.helper_id else offer.helper_id
    db.add(Notification(
        user_id=recipient_id,
        request_id=item.id,
        kind="new_message",
        title="Новое сообщение в Ryadom",
        body=f"{user.display_name}: {payload.text.strip()[:120]}",
    ))
    db.commit()
    db.refresh(message)
    return MessageOutput(
        id=message.id,
        offer_id=message.offer_id,
        sender_id=message.sender_id,
        sender_name=user.display_name,
        text=message.text,
        created_at=message.created_at,
    )


@app.get("/notifications", response_model=list[NotificationOutput])
def list_notifications(user: CurrentUser, db: DbSession) -> list[NotificationOutput]:
    return db.query(Notification).filter(
        Notification.user_id == user.id
    ).order_by(Notification.created_at.desc()).limit(100).all()


@app.patch("/notifications/{notification_id}/read", response_model=NotificationOutput)
def mark_notification_read(notification_id: int, user: CurrentUser, db: DbSession) -> NotificationOutput:
    item = db.query(Notification).filter(
        Notification.id == notification_id,
        Notification.user_id == user.id,
    ).first()
    if item is None:
        raise HTTPException(status_code=404, detail="Notification not found.")
    item.is_read = True
    db.commit()
    db.refresh(item)
    return item


@app.patch("/requests/{request_id}/complete", response_model=RequestOutput)
def complete_request(request_id: str, user: CurrentUser, db: DbSession) -> RequestOutput:
    item = db.get(HelpRequest, request_id)
    if item is None:
        raise HTTPException(status_code=404, detail="Request not found.")
    if item.owner_id != user.id:
        raise HTTPException(status_code=403, detail="Only the request owner can complete it.")
    item.status = "completed"
    db.commit()
    db.refresh(item)
    return request_output(item, user, user)
