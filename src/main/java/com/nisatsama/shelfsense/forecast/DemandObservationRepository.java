package com.nisatsama.shelfsense.forecast;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface DemandObservationRepository extends JpaRepository<DemandObservation, Long>, DemandObservationRepositoryCustom {

    interface DailyAggregateProjection {
        LocalDate getObservationDate();
        Long getUnitsSold();
        BigDecimal getRevenue();
    }

    interface CategoryAggregateProjection {
        String getCategory();
        Long getUnitsSold();
        BigDecimal getRevenue();
        Long getSeriesCount();
    }

    interface SeriesCoverageProjection {
        LocalDate getEarliestDate();
        LocalDate getLatestDate();
        Long getTotalObservations();
        Long getDistinctProducts();
        Long getDistinctLocations();
    }

    interface SeriesPairProjection {
        Long getProductId();
        Long getLocationId();
    }

    @Query("""
            SELECT MIN(d.observationDate) AS earliestDate,
                   MAX(d.observationDate) AS latestDate,
                   COUNT(d.id) AS totalObservations,
                   COUNT(DISTINCT d.product.id) AS distinctProducts,
                   COUNT(DISTINCT d.location.id) AS distinctLocations
            FROM DemandObservation d
            """)
    SeriesCoverageProjection findCoverageSummary();

    @Query("""
            SELECT DISTINCT d.product.id AS productId, d.location.id AS locationId
            FROM DemandObservation d
            ORDER BY d.product.id ASC, d.location.id ASC
            """)
    List<SeriesPairProjection> findDistinctSeriesPairs();

    List<DemandObservation> findByProductIdAndLocationIdOrderByObservationDateAsc(Long productId, Long locationId);

    @Query("""
            SELECT d FROM DemandObservation d
            WHERE d.observationDate >= :sinceDate
            ORDER BY d.product.id ASC, d.location.id ASC, d.observationDate ASC
            """)
    List<DemandObservation> findAllSince(@Param("sinceDate") LocalDate sinceDate);
}
