"""Private intent classification. No database, documents, credentials or model."""
import re
import unicodedata
from typing import Literal
from fastapi import FastAPI
from pydantic import BaseModel, ConfigDict, Field

app = FastAPI(docs_url=None, redoc_url=None, openapi_url=None)


class Question(BaseModel):
    model_config = ConfigDict(extra="forbid")
    text: str = Field(min_length=1, max_length=300)


class Intent(BaseModel):
    topic: Literal["sales", "unpaid", "stock", "expenses", "unknown"]
    period: Literal["month", "week", "today"]


@app.get("/health")
def health():
    return {"status": "UP"}


@app.post("/intent")
def classify(question: Question) -> Intent:
    text = unicodedata.normalize("NFKD", question.text.lower()).encode("ascii", "ignore").decode()
    period = "today" if "aujourd" in text else "week" if "semaine" in text else "month"
    for topic, pattern in (
        ("unpaid", r"impaye|non regle|pas paye|retard|creance"),
        ("stock", r"stock|rupture|reapprovision"),
        ("expenses", r"depense|decaissement|sorties"),
        ("sales", r"vente|chiffre|\bca\b|commercial"),
    ):
        if re.search(pattern, text):
            return Intent(topic=topic, period=period)
    return Intent(topic="unknown", period=period)
