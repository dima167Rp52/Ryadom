from datetime import datetime
from pydantic import BaseModel, ConfigDict, Field


class RegisterInput(BaseModel):
    email: str = Field(min_length=5, max_length=254)
    display_name: str = Field(min_length=2, max_length=60)
    password: str = Field(min_length=10, max_length=128)


class LoginInput(BaseModel):
    email: str = Field(min_length=5, max_length=254)
    password: str = Field(min_length=1, max_length=128)


class UserOutput(BaseModel):
    model_config = ConfigDict(from_attributes=True)
    id: str
    email: str
    display_name: str
    created_at: datetime


class TokenOutput(BaseModel):
    access_token: str
    token_type: str = "bearer"
    user: UserOutput


class RequestCreate(BaseModel):
    title: str = Field(min_length=5, max_length=100)
    description: str = Field(min_length=10, max_length=2000)
    category: str = Field(min_length=2, max_length=30)
    latitude: float = Field(ge=-90, le=90)
    longitude: float = Field(ge=-180, le=180)
    public_location_note: str | None = Field(default=None, max_length=240)


class NearbySearch(BaseModel):
    latitude: float = Field(ge=-90, le=90)
    longitude: float = Field(ge=-180, le=180)
    radius_km: float = Field(default=15, gt=0, le=15)


class RequestOutput(BaseModel):
    id: str
    title: str
    description: str
    category: str
    approximate_latitude: float
    approximate_longitude: float
    distance_km: float | None
    public_location_note: str | None
    status: str
    owner_name: str
    is_mine: bool
    created_at: datetime


class OfferOutput(BaseModel):
    id: str
    request_id: str
    helper_id: str
    helper_name: str | None = None
    created_at: datetime


class MessageCreate(BaseModel):
    text: str = Field(min_length=1, max_length=2000)


class MessageOutput(BaseModel):
    id: str
    offer_id: str
    sender_id: str
    sender_name: str
    text: str
    created_at: datetime


class NotificationOutput(BaseModel):
    model_config = ConfigDict(from_attributes=True)
    id: int
    request_id: str | None
    kind: str
    title: str
    body: str
    is_read: bool
    created_at: datetime
