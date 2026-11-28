package io.testloom.export;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import io.testloom.pipeline.GenerateTestsTest;
import io.testloom.support.PipelineTest;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

class ExportApiTest extends PipelineTest {

    @Test
    void exportsCsvAndWorkbookSafely() throws Exception {
        addDocument("A request is for 1 to 20 working days.");
        llm.reply(GenerateTestsTest.ANALYSIS);
        run("ANALYSE", Map.of());
        mvc.perform(write(post("/api/projects/" + project + "/requirements/approve-all"), session));
        llm.reply(GenerateTestsTest.DESIGN, "{\"testCases\":[" + GenerateTestsTest.testCase("=HYPERLINK(\\\"x\\\"), \\\"quoted\\\"", "POSITIVE", "\"CI-001\"") + ","
            + GenerateTestsTest.testCase("Low", "NEGATIVE", "\"CI-002\"") + "," + GenerateTestsTest.testCase("High", "NEGATIVE", "\"CI-003\"") + "]}");
        run("GENERATE_TESTS", Map.of());

        String csv = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/projects/" + project + "/export.csv").session(session))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String[] lines = csv.split("\r\n");
        assertEquals(4, lines.length, csv);
        assertTrue(lines[1].contains(",TC-001,\"'=HYPERLINK(\"\"x\"\"), \"\"quoted\"\"\","), lines[1]);

        byte[] xlsx = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/projects/" + project + "/export.xlsx").session(session))
            .andReturn().getResponse().getContentAsByteArray();
        try (var wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            assertEquals("Test cases", wb.getSheetName(0));
            assertEquals("Requirements", wb.getSheetName(1));
            assertEquals("Traceability", wb.getSheetName(2));
            assertEquals("TC-001, TC-002, TC-003", wb.getSheet("Traceability").getRow(1).getCell(3).getStringCellValue());
            assertEquals(org.apache.poi.ss.usermodel.CellType.STRING, wb.getSheet("Test cases").getRow(1).getCell(3).getCellType());
        }
    }
}
