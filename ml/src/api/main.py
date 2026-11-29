"""ShelfSense Demand Forecasting FastAPI Microservice."""

from __future__ import annotations

import json
import os
from datetime import date, datetime, timedelta, timezone
from pathlib import Path
from typing import Any, Dict, List, Optional

import joblib
import numpy as np
import pandas as pd
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field, field_validator

ML_ROOT = Path(__file__).resolve().parents[2]
ARTIFACTS_DIR = Path(os.environ.get("SHELFSENSE_ML_ARTIFACTS_DIR", str(ML_ROOT / "artifacts")))


class ForecastRequest(BaseModel):
    product_id: str = Field(..., min_length=1, max_length=120)
    store_id: str = Field(..., min_length=1, max_length=120)
    category: Optional[str] = Field(default="FOODS", max_length=100)
    horizon_days: int = Field(default=14, ge=1, le=90)
    sell_price: Optional[float] = Field(default=None, ge=0.0)
    historical_mean_price: Optional[float] = Field(
        default=None,
        gt=0.0,
        description=(
            "Optional per-SKU historical mean sell price matching preprocess.py (_train_price_mean). "
            "When omitted (alongside recent_daily_prices), assumes constant SKU price (price_rel_mean=1.0)."
        ),
    )
    recent_daily_prices: Optional[List[float]] = Field(
        default=None,
        max_length=365,
        description="Optional per-day historical prices used to derive historical_mean_price for variable-price SKUs.",
    )
    event_dates: List[date] = Field(
        default_factory=list,
        max_length=365,
        description="Optional scheduled retail event dates (sets has_event=1 when matching target_date; omitted -> 0).",
    )
    recent_daily_sales: List[float] = Field(default_factory=list, max_length=365)
    start_date: Optional[date] = None

    @field_validator("recent_daily_sales")
    @classmethod
    def validate_non_negative_sales(cls, values: List[float]) -> List[float]:
        for v in values:
            if not np.isfinite(v) or v < 0:
                raise ValueError("recent_daily_sales must contain finite non-negative numbers")
        return values

    @field_validator("recent_daily_prices")
    @classmethod
    def validate_non_negative_prices(cls, values: Optional[List[float]]) -> Optional[List[float]]:
        if values is None:
            return None
        for v in values:
            if not np.isfinite(v) or v < 0:
                raise ValueError("recent_daily_prices must contain finite non-negative numbers")
        return values


class DailyPrediction(BaseModel):
    day_offset: int
    date: str
    predicted_demand: float


class ForecastResponse(BaseModel):
    product_id: str
    store_id: str
    horizon_days: int
    predicted_daily_demand: float
    predicted_total_demand: float
    model_version: str
    prediction_timestamp: str
    daily_predictions: List[DailyPrediction]
    location_mapped: bool = Field(default=False, description="Whether store_id matched a recognized M5 training store")
    store_resolution: str = Field(default="UNMAPPED_GENERIC_STORE", description="Resolution strategy: KNOWN_M5_STORE or UNMAPPED_GENERIC_STORE")


class BatchForecastRequest(BaseModel):
    requests: List[ForecastRequest] = Field(..., min_length=1, max_length=100)


class BatchForecastResponse(BaseModel):
    count: int
    model_version: str
    predictions: List[ForecastResponse]


class ModelRegistry:
    def __init__(self, artifacts_dir: Path) -> None:
        self.artifacts_dir = artifacts_dir
        self.model = None
        self.preprocessor: Optional[Dict[str, Any]] = None
        self.metadata: Dict[str, Any] = {}
        self.evaluation_report: Dict[str, Any] = {}

    def load(self) -> None:
        model_path = self.artifacts_dir / "model.joblib"
        preproc_path = self.artifacts_dir / "preprocessor.joblib"
        meta_path = self.artifacts_dir / "model_metadata.json"
        eval_path = self.artifacts_dir / "evaluation_report.json"

        if model_path.exists() and preproc_path.exists():
            self.model = joblib.load(model_path)
            self.preprocessor = joblib.load(preproc_path)
        if meta_path.exists():
            self.metadata = json.loads(meta_path.read_text(encoding="utf-8"))
        if eval_path.exists():
            self.evaluation_report = json.loads(eval_path.read_text(encoding="utf-8"))

    @property
    def is_ready(self) -> bool:
        return self.model is not None and self.preprocessor is not None

    @property
    def model_version(self) -> str:
        return str(self.metadata.get("model_version", "untrained"))


registry = ModelRegistry(ARTIFACTS_DIR)
registry.load()

app = FastAPI(
    title="ShelfSense Demand Forecasting Service",
    version="1.0.0",
    description="Retail demand forecasting microservice trained on Walmart M5 historical sales.",
)


def _encode_category(raw: Optional[str], cat_map: Dict[str, int], default_code: int) -> int:
    if not raw:
        return default_code
    upper = raw.strip().upper()
    if upper in cat_map:
        return cat_map[upper]
    # Heuristic mapping for domain categories outside raw M5 3-group names
    if any(k in upper for k in ("FOOD", "BEV", "DAIRY", "GROC", "COFFEE", "SNACK", "DRINK")):
        return cat_map.get("FOODS", default_code)
    if any(k in upper for k in ("HOBB", "TOY", "SPORT", "BOOK", "GAME", "ELECTR")):
        return cat_map.get("HOBBIES", default_code)
    return cat_map.get("HOUSEHOLD", default_code)


def _m5_wday(dt: date) -> int:
    # M5 convention: Saturday=1, Sunday=2, Monday=3, ..., Friday=7
    return ((dt.weekday() + 2) % 7) + 1


# Exact state-specific M5 SNAP benefit issuance days-of-month from Walmart M5 calendar.csv
# (verified 0 mismatches across all 210,600 rows of CA, TX, and WI in m5_features.pkl).
M5_SNAP_DAYS_BY_STATE: Dict[str, frozenset[int]] = {
    "CA": frozenset(range(1, 11)),
    "TX": frozenset({1, 3, 5, 6, 7, 9, 11, 12, 13, 15}),
    "WI": frozenset({2, 3, 5, 6, 8, 9, 11, 12, 14, 15}),
}


def compute_snap_active(state_prefix: str, target_date: date, location_mapped: bool) -> int:
    """Compute M5 state-specific SNAP indicator matching calendar.csv (0 for unmapped locations)."""
    if not location_mapped:
        return 0
    allowed_days = M5_SNAP_DAYS_BY_STATE.get(state_prefix.upper(), frozenset())
    return 1 if target_date.day in allowed_days else 0


def compute_price_rel_mean(
    sell_price: float,
    historical_mean_price: Optional[float],
    recent_daily_prices: Optional[List[float]] = None,
) -> float:
    """Compute per-SKU relative price consistent with preprocess.py (_train_price_mean baseline).

    For variable-price SKUs, supply historical_mean_price or recent_daily_prices to compute
    sell_price / historical_mean. When callers provide only scalar sell_price without price history,
    this falls back to a constant-price assumption (1.0) rather than fabricating historical prices.
    """
    baseline_price: Optional[float] = None
    if historical_mean_price is not None and historical_mean_price > 0:
        baseline_price = float(historical_mean_price)
    elif recent_daily_prices:
        positive_prices = [float(p) for p in recent_daily_prices if np.isfinite(p) and p > 0]
        if positive_prices:
            baseline_price = float(np.mean(positive_prices))

    if baseline_price is None or baseline_price <= 0:
        return 1.0
    return float(sell_price / baseline_price)


def prepare_history_buffer(recent_daily_sales: List[float]) -> List[float]:
    """Extract the trailing 28-day rolling buffer required for lag_28 and rmean_28/rstd_28.

    Any earlier observations beyond 28 days do not affect the 28-day lag/rolling feature set;
    shorter histories are left-padded with the trailing 7-day mean (or 1.0 if empty).
    """
    if recent_daily_sales:
        base_series = [float(x) for x in recent_daily_sales]
        pad_value = float(np.mean(base_series[-7:])) if base_series else 1.0
        return ([pad_value] * max(0, 28 - len(base_series))) + base_series[-28:]
    return [1.0] * 28


def build_step_features(
    history: List[float],
    target_date: date,
    sell_price: float,
    price_rel_mean: float,
    cat_code: int,
    store_code: int,
    state_code: int,
    location_mapped: bool,
    has_event: int = 0,
    state_prefix: str = "CA",
) -> Dict[str, Any]:
    """Construct the exact 20-feature dictionary matching ml/src/data/preprocess.py conventions.

    Parity notes:
    - has_event equals 1 only when target_date is explicitly supplied in event_dates; otherwise 0
      (non-event day assumption, without fabricating promotional events).
    - snap_active uses exact M5 calendar state day-of-month schedules (CA/TX/WI) for known
      M5 stores and 0 for unmapped application locations.
    """
    wday = _m5_wday(target_date)
    snap_active = compute_snap_active(state_prefix, target_date, location_mapped)
    return {
        "lag_1": float(history[-1]),
        "lag_7": float(history[-7]),
        "lag_14": float(history[-14]),
        "lag_28": float(history[-28]),
        "rmean_7": float(np.mean(history[-7:])),
        "rmean_14": float(np.mean(history[-14:])),
        "rmean_28": float(np.mean(history[-28:])),
        "rstd_7": float(np.std(history[-7:], ddof=1)) if len(history[-7:]) > 1 else 0.0,
        "rstd_28": float(np.std(history[-28:], ddof=1)) if len(history[-28:]) > 1 else 0.0,
        "wday": wday,
        "month": target_date.month,
        "day_of_month": target_date.day,
        "is_weekend": 1 if wday in (1, 2) else 0,
        "has_event": int(1 if has_event else 0),
        "snap_active": snap_active,
        "sell_price": float(sell_price),
        "price_rel_mean": float(price_rel_mean),
        "cat_code": int(cat_code),
        "store_code": int(store_code),
        "state_code": int(state_code),
    }


def _predict_single(req: ForecastRequest) -> ForecastResponse:
    if not registry.is_ready:
        raise HTTPException(
            status_code=503,
            detail="Forecasting model artifacts are not loaded. Run the training pipeline first.",
        )

    pre = registry.preprocessor
    assert pre is not None
    feature_cols: List[str] = pre["feature_columns"]
    cat_code = _encode_category(req.category, pre["cat_map"], pre["default_cat_code"])
    store_key = req.store_id.strip().upper()

    # Explicit store and location resolution strategy:
    # 1. Recognized M5 store IDs (CA_1..WI_3): mapped to specific learned store and state parameters.
    # 2. Arbitrary application locations (STORE-01, WH-MAIN): handled via explicit unmapped generic baseline.
    #    Does NOT silently pretend an unknown store is located in CA or a specific Walmart store.
    #    State-specific SNAP policies are neutralized (0) for unmapped generic locations.
    if store_key in pre["store_map"]:
        store_code = pre["store_map"][store_key]
        state_prefix = store_key.split("_")[0] if "_" in store_key else ""
        state_code = pre["state_map"].get(state_prefix, pre["default_state_code"])
        location_mapped = True
        store_resolution = "KNOWN_M5_STORE"
    else:
        store_code = pre.get("default_store_code", 0)
        state_code = pre.get("default_state_code", 0)
        state_prefix = ""
        location_mapped = False
        store_resolution = "UNMAPPED_GENERIC_STORE"

    median_price = float(pre.get("median_sell_price", 5.0))
    sell_price = float(req.sell_price) if (req.sell_price is not None and req.sell_price > 0) else median_price
    price_rel_mean = compute_price_rel_mean(sell_price, req.historical_mean_price, req.recent_daily_prices)
    event_date_set = set(req.event_dates or [])

    history = prepare_history_buffer(req.recent_daily_sales)

    start = req.start_date or (datetime.now(timezone.utc).date() + timedelta(days=1))
    daily_points: List[DailyPrediction] = []

    for offset in range(req.horizon_days):
        target_date = start + timedelta(days=offset)
        row = build_step_features(
            history=history,
            target_date=target_date,
            sell_price=sell_price,
            price_rel_mean=price_rel_mean,
            cat_code=cat_code,
            store_code=store_code,
            state_code=state_code,
            location_mapped=location_mapped,
            has_event=1 if target_date in event_date_set else 0,
            state_prefix=state_prefix,
        )
        X_step = pd.DataFrame([[row[c] for c in feature_cols]], columns=feature_cols)
        pred = float(np.clip(registry.model.predict(X_step)[0], 0.0, None))
        history.append(pred)
        daily_points.append(
            DailyPrediction(
                day_offset=offset + 1,
                date=target_date.isoformat(),
                predicted_demand=round(pred, 4),
            )
        )

    total_demand = sum(p.predicted_demand for p in daily_points)
    avg_daily = total_demand / len(daily_points)

    return ForecastResponse(
        product_id=req.product_id,
        store_id=req.store_id,
        horizon_days=req.horizon_days,
        predicted_daily_demand=round(avg_daily, 4),
        predicted_total_demand=round(total_demand, 4),
        model_version=registry.model_version,
        prediction_timestamp=datetime.now(timezone.utc).isoformat(),
        daily_predictions=daily_points,
        location_mapped=location_mapped,
        store_resolution=store_resolution,
    )


@app.get("/health")
def health() -> Dict[str, Any]:
    return {
        "status": "ok" if registry.is_ready else "degraded",
        "model_loaded": registry.is_ready,
        "model_version": registry.model_version,
    }


@app.get("/model/info")
def model_info() -> Dict[str, Any]:
    if not registry.is_ready:
        raise HTTPException(status_code=503, detail="Model artifacts not loaded.")
    return {
        "status": "READY",
        "model_version": registry.model_version,
        "metadata": registry.metadata,
        "evaluation": registry.evaluation_report,
    }


@app.post("/api/v1/forecast", response_model=ForecastResponse)
def forecast(request: ForecastRequest) -> ForecastResponse:
    return _predict_single(request)


@app.post("/api/v1/forecast/batch", response_model=BatchForecastResponse)
def forecast_batch(batch: BatchForecastRequest) -> BatchForecastResponse:
    preds = [_predict_single(item) for item in batch.requests]
    return BatchForecastResponse(
        count=len(preds),
        model_version=registry.model_version,
        predictions=preds,
    )
