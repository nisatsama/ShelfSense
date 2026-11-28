package com.nisatsama.shelfsense.demo;

import com.nisatsama.shelfsense.auth.DemoProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Automatically provisions the recruiter demo account and sample data on startup when enabled.
 */
@Component
public class DemoSeedRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoSeedRunner.class);

    private final DemoProperties demoProperties;
    private final DemoDataSeeder demoDataSeeder;

    public DemoSeedRunner(DemoProperties demoProperties, DemoDataSeeder demoDataSeeder) {
        this.demoProperties = demoProperties;
        this.demoDataSeeder = demoDataSeeder;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!demoProperties.isEnabled() || !demoProperties.isSeedOnStartup()) {
            return;
        }
        demoDataSeeder.seedDemoData();
        log.info("Recruiter demo account and sample dataset verified for {}", demoProperties.getAccountIdentifier());
    }
}
