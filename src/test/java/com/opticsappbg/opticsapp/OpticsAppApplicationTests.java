package com.opticsappbg.opticsapp;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@SpringBootTest
class OpticsAppApplicationTests {

//    @Test
//    void contextLoads() {
//    }

    private static final Path TEST_DATA_DIR = createTestDataDirectory();

    private static Path createTestDataDirectory() {
        try {
            return Files.createTempDirectory("opticsapp-test-");
        } catch (IOException e) {
            throw new IllegalStateException("Не може да се създаде тестова папка", e);
        }
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add(
                "opticsapp.data-dir",
                () -> TEST_DATA_DIR.toString().replace('\\', '/')
        );
    }

    @Test
    void contextLoads() {
    }
}

