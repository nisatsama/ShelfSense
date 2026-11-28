package com.nisatsama.shelfsense.demo;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;

/**
 * Fails startup immediately when the dedicated {@code demo} profile is active without explicit
 * demo database and JWT settings, preventing any fallback to the operational database.
 */
@Configuration
@Profile("demo")
public class DemoProfileDatasourceValidator implements BeanFactoryPostProcessor, EnvironmentAware {

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) throws BeansException {
        if (environment == null) {
            return;
        }
        String demoUrl = environment.getProperty("spring.datasource.url");
        String demoUsername = environment.getProperty("spring.datasource.username");
        String demoPassword = environment.getProperty("spring.datasource.password");
        String jwtSecret = environment.getProperty("shelfsense.security.jwt.secret");

        if (!StringUtils.hasText(demoUrl) || !StringUtils.hasText(demoUsername) || !StringUtils.hasText(demoPassword)) {
            throw new IllegalStateException(
                    "Demo profile requires SHELF_SENSE_DEMO_DATASOURCE_URL, SHELF_SENSE_DEMO_DATASOURCE_USERNAME, "
                            + "and SHELF_SENSE_DEMO_DATASOURCE_PASSWORD; operational database fallback is disabled."
            );
        }

        String operationalUrl = environment.getProperty("SPRING_DATASOURCE_URL");
        if (StringUtils.hasText(operationalUrl)
                && normalizeUrl(demoUrl).equals(normalizeUrl(operationalUrl))) {
            throw new IllegalStateException(
                    "Demo datasource URL must not point to the operational SPRING_DATASOURCE_URL."
            );
        }

        if (!StringUtils.hasText(jwtSecret)) {
            throw new IllegalStateException(
                    "Demo profile requires SHELF_SENSE_DEMO_JWT_SECRET to isolate demo JWT signatures."
            );
        }
    }

    private static String normalizeUrl(String url) {
        return url.trim();
    }
}
