package cm.mlc.rh.security;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.util.ClassUtils;

import java.util.Arrays;

/** Vérifie la configuration effective avant la création des singletons SQL/JWT. */
@Configuration(proxyBeanMethods = false)
public class InstallationSecretGuard {
    @Bean
    static BeanFactoryPostProcessor installationSecretCheck(ConfigurableEnvironment env) {
        return factory -> {
            String[] profiles = env.getActiveProfiles();
            boolean testSeul = Arrays.equals(profiles, new String[]{"test"});
            if (InstallationSecretPolicy.testMemoireAutorise(testSeul,
                    ClassUtils.isPresent("org.h2.Driver", InstallationSecretGuard.class.getClassLoader()),
                    env.getProperty("spring.datasource.url"),
                    env.getProperty("spring.flyway.enabled", Boolean.class, true))) {
                return;
            }
            var system = env.getSystemEnvironment();
            InstallationSecretPolicy.verifier(
                    (String) system.get("DB_PASSWORD"), (String) system.get("JWT_SECRET"),
                    env.getProperty("spring.datasource.password"), env.getProperty("app.jwt.secret"));
        };
    }
}
