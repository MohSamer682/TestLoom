package io.testloom.core.automation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FileBlocksTest {

    private static final Set<String> ROOTS = Set.of("src/main/java/business/", "src/test/java/tests/");

    @Test
    void readsEachFileBlockInOrder() {
        String reply = """
            Some intro the model added.
            === FILE: src/main/java/business/pages/LoginPage.java ===
            package business.pages;
            class LoginPage {}
            === FILE: src/test/java/tests/LoginTest.java ===
            package tests;
            """;
        var files = FileBlocks.parse(reply, ROOTS);
        assertEquals(List.of("src/main/java/business/pages/LoginPage.java", "src/test/java/tests/LoginTest.java"), List.copyOf(files.keySet()));
        assertEquals("package business.pages;\nclass LoginPage {}\n", files.get("src/main/java/business/pages/LoginPage.java"));
    }

    @Test
    void stripsAFenceAroundTheCode() {
        String reply = "=== FILE: src/test/java/tests/A.java ===\n```java\nclass A {}\n```\n";
        assertEquals("class A {}\n", FileBlocks.parse(reply, ROOTS).get("src/test/java/tests/A.java"));
    }

    @Test
    void refusesAPathThatClimbsOutOfTheProject() {
        var error = assertThrows(IllegalArgumentException.class,
            () -> FileBlocks.parse("=== FILE: src/test/java/tests/../../../../etc/passwd ===\nx", ROOTS));
        assertEquals("The model tried to write outside the allowed folders: src/test/java/tests/../../../../etc/passwd", error.getMessage());
    }

    @Test
    void refusesAPathOutsideTheAllowedFolders() {
        assertThrows(IllegalArgumentException.class, () -> FileBlocks.parse("=== FILE: pom.xml ===\n<project/>", ROOTS));
    }

    @Test
    void refusesAReplyWithNoFiles() {
        var error = assertThrows(IllegalArgumentException.class, () -> FileBlocks.parse("Sorry, no code.", ROOTS));
        assertEquals("The model's reply contains no file blocks.", error.getMessage());
    }
}
