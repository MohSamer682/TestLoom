package core;

import java.time.Duration;
import java.util.logging.Logger;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;

/** Core library for page objects: explicit waits and the only place that touches WebDriver directly. */
public abstract class BasePage {

    protected static final Logger LOG = Logger.getLogger(BasePage.class.getName());
    protected final WebDriver driver;
    protected final WebDriverWait wait;

    protected BasePage() {
        this.driver = DriverManager.get();
        this.wait = new WebDriverWait(driver, Duration.ofSeconds(ConfigReader.getInt("timeoutSeconds")));
    }

    /** Opens a path relative to the configured baseUrl, e.g. open("/login"). */
    protected void open(String path) {
        String url = ConfigReader.get("baseUrl").replaceAll("/$", "") + path;
        LOG.info("Open " + url);
        driver.get(url);
    }

    protected WebElement visible(By locator) {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(locator));
    }

    protected void click(By locator) {
        wait.until(ExpectedConditions.elementToBeClickable(locator)).click();
    }

    protected void type(By locator, String text) {
        WebElement e = visible(locator);
        e.clear();
        e.sendKeys(text);
    }

    protected void select(By locator, String visibleText) {
        new Select(visible(locator)).selectByVisibleText(visibleText);
    }

    protected String text(By locator) {
        return visible(locator).getText().trim();
    }

    protected boolean isVisible(By locator) {
        try {
            return visible(locator).isDisplayed();
        } catch (org.openqa.selenium.TimeoutException e) {
            return false;
        }
    }

    /** Preferred locator: a stable data-test attribute. */
    protected static By testId(String id) {
        return By.cssSelector("[data-test='" + id + "']");
    }
}
