package core;

import org.openqa.selenium.WebDriver;

/** Single point of access to the browser (singleton per thread, so tests can run in parallel). */
public final class DriverManager {

    private static final ThreadLocal<WebDriver> DRIVER = new ThreadLocal<>();

    private DriverManager() {
    }

    public static WebDriver get() {
        WebDriver driver = DRIVER.get();
        if (driver == null) {
            driver = DriverFactory.create(ConfigReader.get("browser"), ConfigReader.getBoolean("headless"));
            DRIVER.set(driver);
        }
        return driver;
    }

    public static void quit() {
        WebDriver driver = DRIVER.get();
        if (driver != null) {
            driver.quit();
            DRIVER.remove();
        }
    }
}
