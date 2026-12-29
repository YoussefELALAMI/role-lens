package com.rolelens.api;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * Reads what the host gives. When something is missing, RoleLens doesn't go online and says what. It looks before
 * anything else starts: otherwise the first error would be about the database, whatever is missing.
 */
@Component
@Profile("online")
class OnlineSettings implements BeanFactoryPostProcessor, EnvironmentAware {

    private static final String DATABASE_URL = "DATABASE_URL";

    /** The environment variables that the host must give. */
    private static final List<String> NEEDED = List.of(DATABASE_URL, "MISTRAL_API_KEY", "NOTICE_NAME", "NOTICE_EMAIL");

    private ConfigurableEnvironment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = (ConfigurableEnvironment) environment;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        List<String> missing = NEEDED.stream()
                .filter(name -> !StringUtils.hasText(environment.getProperty(name)))
                .toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException("RoleLens can't go online without these environment variables: "
                    + String.join(", ", missing));
        }
        // Before every other source: online, the login of your own database must never be used.
        environment.getPropertySources().addFirst(new MapPropertySource(DATABASE_URL,
                DatabaseUrl.toSettings(environment.getRequiredProperty(DATABASE_URL))));
    }
}
