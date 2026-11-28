package core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.testng.ITestListener;
import org.testng.ITestResult;

/** Logs each result and saves a screenshot of failures under target/screenshots. */
public class TestListener implements ITestListener {

    private static final Logger LOG = Logger.getLogger(TestListener.class.getName());

    @Override
    public void onTestSuccess(ITestResult result) {
        LOG.info("PASS " + name(result));
    }

    @Override
    public void onTestFailure(ITestResult result) {
        LOG.severe("FAIL " + name(result) + ": " + result.getThrowable());
        try {
            byte[] png = ((TakesScreenshot) DriverManager.get()).getScreenshotAs(OutputType.BYTES);
            Path file = Path.of("target", "screenshots", result.getMethod().getMethodName() + ".png");
            Files.createDirectories(file.getParent());
            Files.write(file, png);
        } catch (IOException | RuntimeException e) {
            LOG.warning("No screenshot: " + e.getMessage());
        }
    }

    private static String name(ITestResult r) {
        return r.getMethod().getDescription() != null ? r.getMethod().getDescription() : r.getMethod().getMethodName();
    }
}
