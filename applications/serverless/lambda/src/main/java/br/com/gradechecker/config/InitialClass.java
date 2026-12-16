package br.com.gradechecker.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * Name of the class created when there is none (capability serverless-dynamodb-data): class.name of milestones.properties,
 * whose dates it also gets. After that, the classes change only in "Manage classes".
 */
public final class InitialClass {

    static final String DEFAULT_NAME = "Class 1";

    private InitialClass() {
    }

    public static String name() {
        Properties p = new Properties();
        try (InputStream in = InitialClass.class.getResourceAsStream("/milestones.properties")) {
            if (in != null) p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            return DEFAULT_NAME;
        }
        String name = p.getProperty("class.name", "").trim();
        return name.isEmpty() ? DEFAULT_NAME : name;
    }
}
