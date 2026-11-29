package com.nisatsama.shelfsense.forecast;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public class DemandObservationRepositoryImpl implements DemandObservationRepositoryCustom {

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public List<DemandObservationRepository.DailyAggregateProjection> findDailyAggregates(
            Long productId,
            Long locationId,
            String category,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        StringBuilder jpql = new StringBuilder(
                "SELECT d.observationDate, SUM(d.unitsSold), SUM(d.revenue) "
                        + "FROM DemandObservation d WHERE 1 = 1 "
        );
        if (productId != null) jpql.append("AND d.product.id = :productId ");
        if (locationId != null) jpql.append("AND d.location.id = :locationId ");
        if (category != null) jpql.append("AND d.product.category = :category ");
        if (fromDate != null) jpql.append("AND d.observationDate >= :fromDate ");
        if (toDate != null) jpql.append("AND d.observationDate <= :toDate ");
        jpql.append("GROUP BY d.observationDate ORDER BY d.observationDate ASC");

        TypedQuery<Object[]> query = entityManager.createQuery(jpql.toString(), Object[].class);
        if (productId != null) query.setParameter("productId", productId);
        if (locationId != null) query.setParameter("locationId", locationId);
        if (category != null) query.setParameter("category", category);
        if (fromDate != null) query.setParameter("fromDate", fromDate);
        if (toDate != null) query.setParameter("toDate", toDate);

        return query.getResultList().stream()
                .map(row -> (DemandObservationRepository.DailyAggregateProjection) new DailyAggregateRow(
                        (LocalDate) row[0],
                        row[1] != null ? ((Number) row[1]).longValue() : 0L,
                        (BigDecimal) row[2]
                ))
                .toList();
    }

    @Override
    public List<DemandObservationRepository.CategoryAggregateProjection> findCategoryAggregates(
            Long locationId,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        StringBuilder jpql = new StringBuilder(
                "SELECT d.product.category, SUM(d.unitsSold), SUM(d.revenue), "
                        + "COUNT(DISTINCT CONCAT(d.product.id, ':', d.location.id)) "
                        + "FROM DemandObservation d WHERE 1 = 1 "
        );
        if (locationId != null) jpql.append("AND d.location.id = :locationId ");
        if (fromDate != null) jpql.append("AND d.observationDate >= :fromDate ");
        if (toDate != null) jpql.append("AND d.observationDate <= :toDate ");
        jpql.append("GROUP BY d.product.category ORDER BY SUM(d.unitsSold) DESC");

        TypedQuery<Object[]> query = entityManager.createQuery(jpql.toString(), Object[].class);
        if (locationId != null) query.setParameter("locationId", locationId);
        if (fromDate != null) query.setParameter("fromDate", fromDate);
        if (toDate != null) query.setParameter("toDate", toDate);

        return query.getResultList().stream()
                .map(row -> (DemandObservationRepository.CategoryAggregateProjection) new CategoryAggregateRow(
                        (String) row[0],
                        row[1] != null ? ((Number) row[1]).longValue() : 0L,
                        (BigDecimal) row[2],
                        row[3] != null ? ((Number) row[3]).longValue() : 0L
                ))
                .toList();
    }

    private record DailyAggregateRow(LocalDate observationDate, Long unitsSold, BigDecimal revenue)
            implements DemandObservationRepository.DailyAggregateProjection {
        @Override public LocalDate getObservationDate() { return observationDate; }
        @Override public Long getUnitsSold() { return unitsSold; }
        @Override public BigDecimal getRevenue() { return revenue; }
    }

    private record CategoryAggregateRow(String category, Long unitsSold, BigDecimal revenue, Long seriesCount)
            implements DemandObservationRepository.CategoryAggregateProjection {
        @Override public String getCategory() { return category; }
        @Override public Long getUnitsSold() { return unitsSold; }
        @Override public BigDecimal getRevenue() { return revenue; }
        @Override public Long getSeriesCount() { return seriesCount; }
    }
}
