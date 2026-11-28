package core;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** Reads config/<env>.properties from the classpath. Pick the environment with -Denv=staging (default dev). */
public final class ConfigReader {

    private static final Properties PROPS = load(System.getProperty("env", "dev"));

    private ConfigReader() {
    }

    private static Properties load(String env) {
        Properties p = new Properties();
        try (InputStream in = ConfigReader.class.getClassLoader().getResourceAsStream("config/" + env + ".properties")) {
            if (in == null) {
                throw new IllegalStateException("No config/" + env + ".properties on the classpath.");
            }
            p.load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Could not read config for " + env, e);
        }
        return p;
    }

    /** A system property with the same name wins, so CI can override any value. */
    public static String get(String key) {
        String value = System.getProperty(key, PROPS.getProperty(key));
        if (value == null) {
            throw new IllegalStateException("Missing config value: " + key);
        }
        return value;
    }

    public static int getInt(String key) {
        return Integer.parseInt(get(key));
    }

    public static boolean getBoolean(String key) {
        return Boolean.parseBoolean(get(key));
    }
}
