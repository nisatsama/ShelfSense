"""Fast, isolated unit tests for ShelfSense ML modules using synthetic fixtures.

These tests execute in seconds without loading 200MB+ dataset files or retraining models.
"""

from __future__ import annotations

from datetime import date

import numpy as np
import pandas as pd
import pytest
from fastapi import HTTPException
from pydantic import ValidationError

from src.api.main import (
    BatchForecastRequest,
    ForecastRequest,
    ModelRegistry,
    _encode_category,
    build_step_features,
    compute_price_rel_mean,
    compute_snap_active,
    forecast,
    forecast_batch,
    health,
    model_info,
    prepare_history_buffer,
)
from src.data.preprocess import FEATURE_COLUMNS
from src.training.train import compute_metrics


class DummyModel:
    """Lightweight dummy estimator for unit testing inference logic without joblib loading."""

    def __init__(self, constant_pred: float = 3.5) -> None:
        self.constant_pred = constant_pred

    def predict(self, X) -> np.ndarray:
        return np.full(len(X), self.constant_pred)


@pytest.fixture
def mock_registry(monkeypatch):
    """Fixture that configures an in-memory mock ModelRegistry for fast endpoint testing."""
    import src.api.main as main_mod

    reg = ModelRegistry(main_mod.ARTIFACTS_DIR)
    reg.model = DummyModel(constant_pred=4.0)
    reg.preprocessor = {
        "feature_columns": [
            "lag_1", "lag_7", "lag_14", "lag_28",
            "rmean_7", "rmean_14", "rmean_28",
            "rstd_7", "rstd_28", "wday", "month",
            "day_of_month", "is_weekend", "has_event",
            "snap_active", "sell_price", "price_rel_mean",
            "cat_code", "store_code", "state_code",
        ],
        "cat_map": {"FOODS": 0, "HOBBIES": 1, "HOUSEHOLD": 2},
        "store_map": {"CA_1": 0, "TX_1": 1, "WI_1": 2},
        "state_map": {"CA": 0, "TX": 1, "WI": 2},
        "default_cat_code": 0,
        "default_store_code": 0,
        "default_state_code": 0,
        "median_sell_price": 3.50,
    }
    reg.metadata = {
        "model_version": "shelfsense-m5-test-mock",
        "algorithm": "DummyEstimator",
        "test_metrics": {"mae": 0.5, "rmse": 0.8, "wape": 0.15, "bias": 0.0},
    }
    reg.evaluation_report = {"summary": "unit-test-report"}

    monkeypatch.setattr(main_mod, "registry", reg)
    return reg


@pytest.mark.unit
def test_compute_metrics_exact_values() -> None:
    """Verifies that MAE, RMSE, WAPE, and Bias formulas match analytical values."""
    actual = np.array([2.0, 4.0, 6.0])
    pred = np.array([3.0, 4.0, 5.0])

    metrics = compute_metrics(actual, pred)
    assert metrics["mae"] == round(2.0 / 3.0, 4)
    assert metrics["rmse"] == round(np.sqrt(2.0 / 3.0), 4)
    assert metrics["wape"] == round(2.0 / 12.0, 4)
    assert metrics["bias"] == 0.0


@pytest.mark.unit
def test_compute_metrics_perfect_prediction() -> None:
    """Zero errors must yield exactly 0.0 for all distance metrics."""
    actual = np.array([10.0, 20.0, 30.0])
    pred = np.array([10.0, 20.0, 30.0])

    metrics = compute_metrics(actual, pred)
    assert metrics["mae"] == 0.0
    assert metrics["rmse"] == 0.0
    assert metrics["wape"] == 0.0
    assert metrics["bias"] == 0.0


@pytest.mark.unit
def test_pydantic_forecast_request_valid() -> None:
    """ForecastRequest accepts valid operational parameters."""
    req = ForecastRequest(
        product_id="SKU-100",
        store_id="STORE-1",
        category="FOODS",
        horizon_days=14,
        sell_price=4.99,
        recent_daily_sales=[3.0, 4.0, 2.0, 5.0],
    )
    assert req.product_id == "SKU-100"
    assert req.horizon_days == 14
    assert req.sell_price == 4.99
    assert len(req.recent_daily_sales) == 4


@pytest.mark.unit
def test_pydantic_forecast_request_validation_errors() -> None:
    """Rejects negative sales, invalid horizons, and empty IDs."""
    # Negative daily sales
    with pytest.raises(ValidationError):
        ForecastRequest(
            product_id="SKU-1",
            store_id="STORE-1",
            recent_daily_sales=[2.0, -1.0, 3.0],
        )

    # Zero or negative horizon
    with pytest.raises(ValidationError):
        ForecastRequest(product_id="SKU-1", store_id="STORE-1", horizon_days=0)

    # Excessive horizon (> 90 days)
    with pytest.raises(ValidationError):
        ForecastRequest(product_id="SKU-1", store_id="STORE-1", horizon_days=91)

    # Empty product ID
    with pytest.raises(ValidationError):
        ForecastRequest(product_id="", store_id="STORE-1")


@pytest.mark.unit
def test_fastapi_health_endpoint(mock_registry) -> None:
    """Health endpoint reports healthy status and loaded model."""
    res = health()
    assert res["status"] == "ok"
    assert res["model_loaded"] is True
    assert res["model_version"] == "shelfsense-m5-test-mock"


@pytest.mark.unit
def test_fastapi_model_info_endpoint(mock_registry) -> None:
    """Model info endpoint surfaces version, metadata, and evaluation summary."""
    info = model_info()
    assert info["status"] == "READY"
    assert info["model_version"] == "shelfsense-m5-test-mock"
    assert "metadata" in info
    assert "evaluation" in info


@pytest.mark.unit
def test_fastapi_forecast_single_prediction(mock_registry) -> None:
    """Single forecast returns exact daily projections matching requested horizon."""
    req = ForecastRequest(
        product_id="FOODS_3_090",
        store_id="CA_1",
        category="FOODS",
        horizon_days=7,
        sell_price=3.48,
        recent_daily_sales=[4, 5, 4, 3, 5, 4, 5],
    )
    res = forecast(req)
    assert res.product_id == "FOODS_3_090"
    assert res.store_id == "CA_1"
    assert res.horizon_days == 7
    assert len(res.daily_predictions) == 7
    assert res.predicted_daily_demand == 4.0
    assert res.predicted_total_demand == 28.0
    assert res.daily_predictions[0].day_offset == 1
    assert res.daily_predictions[6].day_offset == 7


@pytest.mark.unit
def test_fastapi_forecast_batch(mock_registry) -> None:
    """Batch forecast handles multiple requests and preserves per-item predictions."""
    batch_req = BatchForecastRequest(
        requests=[
            ForecastRequest(product_id="SKU-A", store_id="CA_1", horizon_days=5),
            ForecastRequest(product_id="SKU-B", store_id="TX_1", horizon_days=10),
        ]
    )
    res = forecast_batch(batch_req)
    assert res.count == 2
    assert len(res.predictions) == 2
    assert res.predictions[0].product_id == "SKU-A"
    assert res.predictions[0].horizon_days == 5
    assert res.predictions[1].product_id == "SKU-B"
    assert res.predictions[1].horizon_days == 10


@pytest.mark.unit
def test_fastapi_unloaded_model_raises_503(monkeypatch) -> None:
    """When model artifacts are missing, endpoints return clean 503 Service Unavailable."""
    import src.api.main as main_mod

    unloaded = ModelRegistry(main_mod.ARTIFACTS_DIR)
    unloaded.model = None
    unloaded.preprocessor = None
    monkeypatch.setattr(main_mod, "registry", unloaded)

    h = health()
    assert h["status"] == "degraded"
    assert h["model_loaded"] is False

    with pytest.raises(HTTPException) as exc_info:
        model_info()
    assert exc_info.value.status_code == 503

    req = ForecastRequest(product_id="SKU-1", store_id="STORE-1", horizon_days=7)
    with pytest.raises(HTTPException) as exc_info:
        forecast(req)
    assert exc_info.value.status_code == 503


@pytest.mark.unit
def test_location_mapping_known_vs_unmapped_store(mock_registry) -> None:
    """Verifies that known M5 stores and unmapped application locations resolve explicitly."""
    # Known M5 store (CA_1)
    req_known = ForecastRequest(
        product_id="FOODS_3_090",
        store_id="CA_1",
        category="FOODS",
        horizon_days=7,
    )
    res_known = forecast(req_known)
    assert res_known.location_mapped is True
    assert res_known.store_resolution == "KNOWN_M5_STORE"

    # Unmapped application location (STORE-01 or WH-MAIN)
    req_unmapped = ForecastRequest(
        product_id="FOODS_3_090",
        store_id="WH-MAIN",
        category="FOODS",
        horizon_days=7,
    )
    res_unmapped = forecast(req_unmapped)
    assert res_unmapped.location_mapped is False
    assert res_unmapped.store_resolution == "UNMAPPED_GENERIC_STORE"


@pytest.mark.unit
def test_empty_and_short_history_padding(mock_registry) -> None:
    """Verifies that empty and short sales history are safely padded without NaN or runtime exceptions."""
    # Empty history
    req_empty = ForecastRequest(
        product_id="SKU-1",
        store_id="STORE-01",
        recent_daily_sales=[],
        horizon_days=14,
    )
    res_empty = forecast(req_empty)
    assert len(res_empty.daily_predictions) == 14
    assert res_empty.predicted_daily_demand > 0

    # Short history (3 days)
    req_short = ForecastRequest(
        product_id="SKU-2",
        store_id="STORE-01",
        recent_daily_sales=[5.0, 7.0, 6.0],
        horizon_days=28,
    )
    res_short = forecast(req_short)
    assert len(res_short.daily_predictions) == 28
    assert res_short.predicted_total_demand > 0


@pytest.mark.unit
def test_fastapi_batch_covers_retail_categories_and_finite_outputs(mock_registry) -> None:
    """Verifies multi-category batch forecasts return finite non-negative daily predictions."""
    categories = ["GROCERY", "BEVERAGES", "PERSONAL_CARE", "HOUSEHOLD", "ELECTRONICS", "STATIONERY"]
    batch_req = BatchForecastRequest(
        requests=[
            ForecastRequest(
                product_id=f"SKU-{idx}",
                store_id="CA_1" if idx % 2 == 0 else "TX_1",
                category=cat,
                horizon_days=28,
                sell_price=5.0 + idx,
                recent_daily_sales=[2.0, 3.0, 4.0, 3.0, 5.0, 6.0, 4.0],
            )
            for idx, cat in enumerate(categories)
        ]
    )
    res = forecast_batch(batch_req)
    assert res.count == len(categories)
    assert res.model_version == "shelfsense-m5-test-mock"
    for item in res.predictions:
        assert item.horizon_days == 28
        assert len(item.daily_predictions) == 28
        assert np.isfinite(item.predicted_daily_demand) and item.predicted_daily_demand >= 0
        assert np.isfinite(item.predicted_total_demand) and item.predicted_total_demand >= 0
        assert all(np.isfinite(pt.predicted_demand) and pt.predicted_demand >= 0 for pt in item.daily_predictions)


@pytest.mark.unit
def test_batch_and_input_validation_rejects_invalid_values() -> None:
    """Rejects NaN/Inf sales history, empty batches, and over-limit batches."""
    with pytest.raises(ValidationError):
        ForecastRequest(product_id="SKU-NAN", store_id="CA_1", recent_daily_sales=[1.0, float("nan"), 2.0])

    with pytest.raises(ValidationError):
        ForecastRequest(product_id="SKU-INF", store_id="CA_1", recent_daily_sales=[1.0, float("inf")])

    with pytest.raises(ValidationError):
        BatchForecastRequest(requests=[])

    with pytest.raises(ValidationError):
        BatchForecastRequest(
            requests=[ForecastRequest(product_id=f"SKU-{i}", store_id="CA_1") for i in range(101)]
        )


@pytest.mark.unit
def test_feature_construction_matches_preprocessing_formulas() -> None:
    """Inference lag, rolling, price_rel_mean, and calendar features match preprocess.py definitions."""
    sales_60d = [float((i % 7) + 2 + (i // 10)) for i in range(60)]
    target_dt = date(2026, 11, 7)  # Saturday -> M5 wday=1, is_weekend=1, snap_active=1 (day <= 10)

    # Compute ground-truth step features using exact preprocess.py pandas operations
    s = pd.Series(sales_60d + [0.0], dtype=np.float64)
    shifted = s.shift(1)
    idx = len(sales_60d)

    buf_60 = prepare_history_buffer(sales_60d)
    buf_28 = prepare_history_buffer(sales_60d[-28:])
    assert buf_60 == buf_28
    assert len(buf_60) == 28

    # Constant-price SKU gets price_rel_mean == 1.0 regardless of catalog price level
    assert compute_price_rel_mean(29.95, None) == 1.0
    assert compute_price_rel_mean(4.50, None) == 1.0
    # Variable-price SKU uses historical_mean_price or recent_daily_prices without clipping distortion
    assert compute_price_rel_mean(3.00, 6.00) == pytest.approx(0.5)
    assert compute_price_rel_mean(2.70, None, [4.00, 5.00]) == pytest.approx(2.70 / 4.50)

    row = build_step_features(
        history=buf_60,
        target_date=target_dt,
        sell_price=29.95,
        price_rel_mean=compute_price_rel_mean(29.95, None),
        cat_code=1,
        store_code=2,
        state_code=0,
        location_mapped=True,
        has_event=1,
    )

    assert list(row.keys()) == FEATURE_COLUMNS
    assert row["lag_1"] == pytest.approx(float(s.shift(1).iloc[idx]))
    assert row["lag_7"] == pytest.approx(float(s.shift(7).iloc[idx]))
    assert row["lag_14"] == pytest.approx(float(s.shift(14).iloc[idx]))
    assert row["lag_28"] == pytest.approx(float(s.shift(28).iloc[idx]))
    assert row["rmean_7"] == pytest.approx(float(shifted.rolling(7).mean().iloc[idx]))
    assert row["rmean_14"] == pytest.approx(float(shifted.rolling(14).mean().iloc[idx]))
    assert row["rmean_28"] == pytest.approx(float(shifted.rolling(28).mean().iloc[idx]))
    assert row["rstd_7"] == pytest.approx(float(shifted.rolling(7).std().iloc[idx]))
    assert row["rstd_28"] == pytest.approx(float(shifted.rolling(28).std().iloc[idx]))
    assert row["wday"] == 1
    assert row["is_weekend"] == 1
    assert row["has_event"] == 1
    assert row["snap_active"] == 1
    assert row["price_rel_mean"] == 1.0


@pytest.mark.unit
def test_prediction_equivalence_and_day_offset_ordering(mock_registry) -> None:
    """60d vs 28d trailing history produces identical outputs and ordered day_offset 1..H."""
    sales_60 = [float((i % 5) + 3) for i in range(60)]
    start_dt = date(2026, 12, 1)
    res_60 = forecast(
        ForecastRequest(
            product_id="ELEC_1_001",
            store_id="CA_1",
            category="ELECTRONICS",
            horizon_days=14,
            sell_price=16.90,
            recent_daily_sales=sales_60,
            start_date=start_dt,
        )
    )
    res_28 = forecast(
        ForecastRequest(
            product_id="ELEC_1_001",
            store_id="CA_1",
            category="ELECTRONICS",
            horizon_days=14,
            sell_price=16.90,
            recent_daily_sales=sales_60[-28:],
            start_date=start_dt,
        )
    )

    assert [p.day_offset for p in res_60.daily_predictions] == list(range(1, 15))
    assert res_60.daily_predictions == res_28.daily_predictions
    assert res_60.predicted_daily_demand == res_28.predicted_daily_demand
    assert res_60.predicted_total_demand == res_28.predicted_total_demand


@pytest.mark.unit
def test_snap_schedules_and_demo_category_store_mappings(mock_registry) -> None:
    """Verifies state-specific M5 SNAP schedules (CA/TX/WI), unmapped isolation, and demo category mappings."""
    # Exact M5 SNAP calendar differences between CA (1..10) and TX ({1,3,5,6,7,9,11,12,13,15}) / WI ({2,3,5,6,8,9,11,12,14,15})
    assert compute_snap_active("CA", date(2026, 5, 2), True) == 1
    assert compute_snap_active("TX", date(2026, 5, 2), True) == 0
    assert compute_snap_active("WI", date(2026, 5, 2), True) == 1
    assert compute_snap_active("TX", date(2026, 5, 11), True) == 1
    assert compute_snap_active("CA", date(2026, 5, 11), True) == 0
    assert compute_snap_active("WI", date(2026, 5, 14), True) == 1
    assert compute_snap_active("TX", date(2026, 5, 14), True) == 0
    assert compute_snap_active("TX", date(2026, 5, 1), False) == 0

    cat_map = mock_registry.preprocessor["cat_map"]
    assert _encode_category("GROCERY", cat_map, 0) == cat_map["FOODS"]
    assert _encode_category("BEVERAGES", cat_map, 0) == cat_map["FOODS"]
    assert _encode_category("ELECTRONICS", cat_map, 0) == cat_map["HOBBIES"]
    assert _encode_category("HOUSEHOLD", cat_map, 0) == cat_map["HOUSEHOLD"]
    assert _encode_category("PERSONAL_CARE", cat_map, 0) == cat_map["HOUSEHOLD"]
    assert _encode_category("STATIONERY", cat_map, 0) == cat_map["HOUSEHOLD"]


@pytest.mark.unit
def test_snap_schedules_match_java_canonical_definition() -> None:
    """Ensures Python inference M5_SNAP_DAYS_BY_STATE matches Java seeder src/main/resources/m5_snap_schedules.json."""
    import json
    from pathlib import Path
    from src.api.main import M5_SNAP_DAYS_BY_STATE

    shared_path = Path(__file__).resolve().parents[2] / "src" / "main" / "resources" / "m5_snap_schedules.json"
    assert shared_path.exists(), f"Missing canonical SNAP schedule file: {shared_path}"
    java_schedules = json.loads(shared_path.read_text(encoding="utf-8"))

    assert set(java_schedules.keys()) == set(M5_SNAP_DAYS_BY_STATE.keys())
    for state, days in java_schedules.items():
        assert frozenset(days) == M5_SNAP_DAYS_BY_STATE[state]
        for day in range(1, 32):
            dt = date(2026, 5, day)
            assert compute_snap_active(state, dt, True) == (1 if day in days else 0)

