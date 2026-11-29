package com.nisatsama.shelfsense.forecast;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ForecastProvisioningRunRepository extends JpaRepository<ForecastProvisioningRun, Long> {

    Optional<ForecastProvisioningRun> findTopByOrderByStartedAtDescIdDesc();
}
