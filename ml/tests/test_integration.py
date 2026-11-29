"""Integration tests for ShelfSense ML artifacts, real model inference, and dataset splits.

These tests run against saved disk artifacts (model.joblib, preprocessor.joblib, evaluation_report.json)
without triggering expensive full retraining or downloading raw datasets.
"""

from __future__ import annotations

import json
from pathlib import Path

import joblib
import pandas as pd
import pytest

from src.api.main import (
    BatchForecastRequest,
    ForecastRequest,
    forecast,
    forecast_batch,
    health,
    model_info,
    registry,
)
from src.data.preprocess import ARTIFACTS_DIR, FEATURE_COLUMNS, PROCESSED_DIR


@pytest.mark.integration
def test_saved_artifacts_exist_and_load() -> None:
    """Verifies all required production model artifacts exist on disk and load correctly."""
    model_path = ARTIFACTS_DIR / "model.joblib"
    pre_path = ARTIFACTS_DIR / "preprocessor.joblib"
    meta_path = ARTIFACTS_DIR / "model_metadata.json"
    eval_path = ARTIFACTS_DIR / "evaluation_report.json"

    assert model_path.exists(), f"Missing model artifact: {model_path}"
    assert pre_path.exists(), f"Missing preprocessor artifact: {pre_path}"
    assert meta_path.exists(), f"Missing metadata artifact: {meta_path}"
    assert eval_path.exists(), f"Missing evaluation report: {eval_path}"

    model = joblib.load(model_path)
    assert hasattr(model, "predict"), "Trained model must expose a .predict() method"

    pre = joblib.load(pre_path)
    assert "feature_columns" in pre
    assert "cat_map" in pre
    assert "store_map" in pre
    assert "state_map" in pre

    meta = json.loads(meta_path.read_text(encoding="utf-8"))
    assert meta["model_version"].startswith("shelfsense-m5")
    assert meta["test_metrics"]["mae"] > 0
    assert meta["test_metrics"]["rmse"] > 0
    assert meta["test_metrics"]["wape"] > 0

    report = json.loads(eval_path.read_text(encoding="utf-8"))
    assert len(report["daily_actual_vs_predicted"]) == 28


@pytest.mark.integration
def test_end_to_end_real_model_inference() -> None:
    """Performs live inference using the actual trained HistGradientBoosting model."""
    registry.load()
    assert registry.is_ready is True

    # Health & Info
    h = health()
    assert h["status"] == "ok"
    assert h["model_loaded"] is True

    info = model_info()
    assert info["status"] == "READY"

    # Single Forecast
    req = ForecastRequest(
        product_id="FOODS_3_090",
        store_id="CA_1",
        category="FOODS",
        horizon_days=14,
        sell_price=3.48,
        recent_daily_sales=[4, 5, 3, 6, 7, 5, 4, 3, 5, 6, 4, 5, 6, 7],
    )
    res = forecast(req)
    assert res.product_id == "FOODS_3_090"
    assert res.horizon_days == 14
    assert len(res.daily_predictions) == 14
    assert res.predicted_daily_demand >= 0.0
    assert res.predicted_total_demand >= 0.0
    assert res.location_mapped is True
    assert res.store_resolution == "KNOWN_M5_STORE"

    # Unmapped application location (STORE-01)
    req_unmapped = ForecastRequest(
        product_id="FOODS_3_090",
        store_id="STORE-01",
        category="FOODS",
        horizon_days=14,
        sell_price=3.48,
        recent_daily_sales=[4, 5, 3, 6, 7, 5, 4, 3, 5, 6, 4, 5, 6, 7],
    )
    res_unmapped = forecast(req_unmapped)
    assert res_unmapped.location_mapped is False
    assert res_unmapped.store_resolution == "UNMAPPED_GENERIC_STORE"
    assert len(res_unmapped.daily_predictions) == 14

    # Batch Forecast
    batch = BatchForecastRequest(
        requests=[
            ForecastRequest(product_id="SKU-1", store_id="TX_1", horizon_days=7, recent_daily_sales=[2, 3, 2, 4]),
            ForecastRequest(product_id="SKU-2", store_id="WI_2", horizon_days=7, recent_daily_sales=[1, 0, 2, 1]),
        ]
    )
    batch_res = forecast_batch(batch)
    assert batch_res.count == 2
    assert len(batch_res.predictions) == 2


@pytest.mark.integration
def test_processed_features_temporal_integrity() -> None:
    """Verifies that the preprocessed feature dataset has zero future leakage."""
    features_path = PROCESSED_DIR / "m5_features.pkl"
    if not features_path.exists():
        pytest.skip("m5_features.pkl not found; skipping feature dataset check.")

    df = pd.read_pickle(features_path)
    assert set(FEATURE_COLUMNS).issubset(df.columns)

    train_max = df.loc[df["split"] == "train", "day_num"].max()
    val_min = df.loc[df["split"] == "val", "day_num"].min()
    val_max = df.loc[df["split"] == "val", "day_num"].max()
    test_min = df.loc[df["split"] == "test", "day_num"].min()

    assert train_max < val_min, "Train period must strictly precede validation period."
    assert val_max < test_min, "Validation period must strictly precede test period."
    assert not df[FEATURE_COLUMNS].isna().any().any(), "Feature columns must not contain NaNs."


@pytest.mark.integration
def test_real_model_variable_price_and_event_parity() -> None:
    """Verifies real trained model behavior for variable-price SKUs and calendar event flags."""
    from datetime import date, timedelta

    registry.load()
    assert registry.is_ready is True

    sales_hist = [float((i % 7) + 2) for i in range(28)]
    start_dt = date(2026, 4, 1)

    # 1. Variable-price SKU: promotion (price < historical mean) vs hike (price > mean) vs omitted history
    res_promo = forecast(
        ForecastRequest(
            product_id="FOODS_3_090",
            store_id="CA_1",
            category="FOODS",
            horizon_days=7,
            sell_price=2.80,
            historical_mean_price=4.20,
            recent_daily_sales=sales_hist,
            start_date=start_dt,
        )
    )
    res_via_price_series = forecast(
        ForecastRequest(
            product_id="FOODS_3_090",
            store_id="CA_1",
            category="FOODS",
            horizon_days=7,
            sell_price=2.80,
            recent_daily_prices=[4.20] * 28,
            recent_daily_sales=sales_hist,
            start_date=start_dt,
        )
    )
    res_no_price_hist = forecast(
        ForecastRequest(
            product_id="FOODS_3_090",
            store_id="CA_1",
            category="FOODS",
            horizon_days=7,
            sell_price=2.80,
            recent_daily_sales=sales_hist,
            start_date=start_dt,
        )
    )

    assert res_promo.daily_predictions == res_via_price_series.daily_predictions
    assert res_promo.predicted_total_demand != res_no_price_hist.predicted_total_demand

    # 2. Event dates: explicit event_dates toggles has_event=1 on matching day vs omitted -> 0
    event_day = start_dt + timedelta(days=2)
    res_event = forecast(
        ForecastRequest(
            product_id="FOODS_3_090",
            store_id="CA_1",
            category="FOODS",
            horizon_days=7,
            sell_price=4.20,
            historical_mean_price=4.20,
            event_dates=[event_day],
            recent_daily_sales=sales_hist,
            start_date=start_dt,
        )
    )
    res_no_event = forecast(
        ForecastRequest(
            product_id="FOODS_3_090",
            store_id="CA_1",
            category="FOODS",
            horizon_days=7,
            sell_price=4.20,
            historical_mean_price=4.20,
            recent_daily_sales=sales_hist,
            start_date=start_dt,
        )
    )
    assert res_event.daily_predictions[0] == res_no_event.daily_predictions[0]
    assert res_event.daily_predictions[1] == res_no_event.daily_predictions[1]
    assert res_event.daily_predictions[2] != res_no_event.daily_predictions[2]

    # 3. Direct M5 dataset row parity (when m5_features.pkl is present)
    features_path = PROCESSED_DIR / "m5_features.pkl"
    if features_path.exists():
        from src.api.main import build_step_features

        df = pd.read_pickle(features_path)
        ev_candidates = df[(df["split"] == "val") & (df["has_event"] == 1) & (df["state_id"] == "CA")]
        if not ev_candidates.empty:
            row = ev_candidates.iloc[0]
            sid = row["id"]
            series_df = df[df["id"] == sid].sort_values("day_num")
            idx_pos = series_df.index.get_loc(ev_candidates.index[0])
            if idx_pos >= 28:
                hist_28 = series_df.iloc[idx_pos - 28 : idx_pos]["sales"].astype(float).tolist()
                feat = build_step_features(
                    history=hist_28,
                    target_date=pd.Timestamp(row["date"]).date(),
                    sell_price=float(row["sell_price"]),
                    price_rel_mean=float(row["price_rel_mean"]),
                    cat_code=int(row["cat_code"]),
                    store_code=int(row["store_code"]),
                    state_code=int(row["state_code"]),
                    location_mapped=True,
                    has_event=1,
                )
                for col in FEATURE_COLUMNS:
                    assert feat[col] == pytest.approx(float(row[col]), rel=1e-5, abs=1e-5), f"Mismatch in {col}"

        # Verify zero SNAP mismatches across all 210,600 M5 rows (CA, TX, and WI)
        from src.api.main import compute_snap_active

        snap_preds = [
            compute_snap_active(state, pd.Timestamp(dt).date(), True)
            for state, dt in zip(df["state_id"], df["date"])
        ]
        assert (df["snap_active"].to_numpy() == snap_preds).all()


@pytest.mark.integration
def test_java_batch_contract_payload_all_demo_categories_and_stores() -> None:
    """Replays the exact 6-field Java MlPredictionPayload contract across all 6 demo categories and 4 stores."""
    import math

    registry.load()
    assert registry.is_ready is True

    demo_samples = [
        ("FOODS_3_090", "CA_1", "GROCERY", 4.50),
        ("BEV_1_042", "CA_2", "BEVERAGES", 8.75),
        ("CARE_1_055", "CA_3", "PERSONAL_CARE", 6.20),
        ("HOUSE_1_301", "TX_1", "HOUSEHOLD", 12.50),
        ("ELEC_1_001", "CA_1", "ELECTRONICS", 16.90),
        ("STAT_1_001", "TX_1", "STATIONERY", 12.90),
    ]
    history_60d = [float(3 + (i % 7)) for i in range(60)]
    batch_req = BatchForecastRequest(
        requests=[
            ForecastRequest(
                product_id=sku,
                store_id=store,
                category=cat,
                horizon_days=28,
                sell_price=price,
                recent_daily_sales=history_60d,
            )
            for sku, store, cat, price in demo_samples
        ]
    )
    batch_res = forecast_batch(batch_req)
    assert batch_res.count == 6
    assert batch_res.model_version == "shelfsense-m5-hgbr-1.0.0"
    for idx, pred in enumerate(batch_res.predictions):
        assert pred.location_mapped is True
        assert pred.store_resolution == "KNOWN_M5_STORE"
        assert pred.horizon_days == 28
        assert len(pred.daily_predictions) == 28
        assert [pt.day_offset for pt in pred.daily_predictions] == list(range(1, 29))
        assert math.isfinite(pred.predicted_daily_demand) and pred.predicted_daily_demand >= 0.0
        assert all(math.isfinite(pt.predicted_demand) and pt.predicted_demand >= 0.0 for pt in pred.daily_predictions)
        assert pred.product_id == demo_samples[idx][0]
        assert pred.store_id == demo_samples[idx][1]
