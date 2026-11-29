package com.nisatsama.shelfsense.forecast;

import java.time.LocalDate;
import java.util.List;

public interface DemandObservationRepositoryCustom {

    List<DemandObservationRepository.DailyAggregateProjection> findDailyAggregates(
            Long productId,
            Long locationId,
            String category,
            LocalDate fromDate,
            LocalDate toDate
    );

    List<DemandObservationRepository.CategoryAggregateProjection> findCategoryAggregates(
            Long locationId,
            LocalDate fromDate,
            LocalDate toDate
    );
}
