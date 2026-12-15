package com.ecom.backend.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Loads the existing backend .env file without overriding process environment variables. */
public class DotEnvEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {
    @Override public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Path file = Files.isRegularFile(Path.of(".env")) ? Path.of(".env") : Path.of("backend", ".env");
        if (!Files.isRegularFile(file)) return;
        Map<String,Object> values = new LinkedHashMap<>();
        try {
            for (String raw : Files.readAllLines(file)) {
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                if (line.startsWith("export ")) line = line.substring(7).trim();
                int equals = line.indexOf('=');
                if (equals <= 0) continue;
                String key = line.substring(0, equals).trim();
                String value = line.substring(equals + 1).trim();
                if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'"))))
                    value = value.substring(1, value.length() - 1);
                else {
                    int comment = value.indexOf(" #");
                    if (comment >= 0) value = value.substring(0, comment).trim();
                }
                values.put(key, value);
            }
        } catch (IOException ignored) {
            return;
        }
        if (!values.isEmpty()) environment.getPropertySources().addLast(new MapPropertySource("backendDotEnv", values));
    }
    @Override public int getOrder() { return Ordered.LOWEST_PRECEDENCE; }
}
