package core;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.Listeners;

/** Test scripts extend this. The browser opens on first use and closes after each test. */
@Listeners(TestListener.class)
public abstract class BaseTest {

    @AfterMethod(alwaysRun = true)
    public void closeBrowser() {
        DriverManager.quit();
    }
}
