/*
 * Copyright 2020 lambdaprime
 * 
 * Website: https://github.com/lambdaprime/xfunction
 * 
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *     http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package id.xfunction.tests.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import id.xfunction.cli.ArgumentParsingException;
import id.xfunction.cli.CommandOptions;
import id.xfunction.cli.CommandOptions.Config;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

public class CommandOptionsTest {

    @Test
    public void test_collectOptions() {
        assertThrows(
                ArgumentParsingException.class,
                () ->
                        CommandOptions.fromArgs(
                                new String[] {"-k", "value", "arg1", "arg2", "arg3"}));
        assertEquals(
                "{k=value, arg3=}",
                CommandOptions.fromArgs(
                                new Config().withIgnoreParsingExceptions(),
                                new String[] {"-k", "value", "arg1", "arg2", "-arg3"})
                        .toString());

        CommandOptions props =
                CommandOptions.fromArgs(new String[] {"-k1", "value", "--k2", "arg2", "-k3"});
        assertEquals("{k1=value, k2=arg2, k3=}", props.toString());

        props =
                CommandOptions.fromArgs(
                        new String[] {"-k1=value", "--k2==arg2", "-k3=", "-b1", "true", "-b2"});
        assertEquals("{k1=value, k2==arg2, k3=, b1=true, b2=}", props.toString());
        assertEquals(true, props.isOptionTrue("b1"));
        assertEquals(true, props.isOptionTrue("b2"));
    }

    @Test
    public void test_aliases() {
        // Test aliases: if aliases contains {"output": "o"},
        // then both "-output val" and "-o val" will set the same option value.
        var config = new Config().withAliases(Map.of("output", "o"));
        var props = CommandOptions.fromArgs(config, new String[] {"-output", "myvalue"});
        assertEquals("myvalue", props.getOption("output").orElse(null));

        // Test that original option name still works
        props = CommandOptions.fromArgs(config, new String[] {"-o", "myvalue2"});
        assertEquals("myvalue2", props.getOption("output").orElse(null));
        assertEquals("myvalue2", props.getOption("o").orElse(null));

        // Test that missing alias returns empty
        assertEquals(null, props.getOption("nonexistent").orElse(null));

        // Test that next option overwrites previous even for aliases
        props = CommandOptions.fromArgs(config, new String[] {"-output", "-o", "myvalue2"});
        assertEquals("myvalue2", props.getOption("output").orElse(null));
        assertEquals("myvalue2", props.getOption("o").orElse(null));
        props = CommandOptions.fromArgs(config, new String[] {"-o", "myvalue2", "-output"});
        assertEquals("", props.getOption("output").orElse(null));
        assertEquals("", props.getOption("o").orElse(null));
    }

    /** Test for reading option value from file */
    @Test
    public void test_getOption_fromFile() throws Exception {
        var tempFile = Files.createTempFile("test_option_value", ".txt");
        Files.writeString(tempFile, "file_value");

        var props =
                CommandOptions.fromArgs(
                        new Config().withFileOptionReading(), new String[] {"-k", "@" + tempFile});
        assertEquals("file_value", props.getOption("k").orElse(null));
        assertEquals(Optional.empty(), props.getOption("foo"));

        Files.delete(tempFile);
    }

    @ParameterizedTest(
            name =
                    "getOption from file with config enabled={0}, prefix={1}, value={2} ->"
                            + " expected={3}")
    @CsvSource({
        "false, @, @test.txt, @test.txt",
        "true, @, @test.txt, file content",
        "true, %, %test.txt, file content"
    })
    void test_getOption_fromFile_parameterized(
            boolean enabled,
            String prefix,
            String optionValue,
            String expectedValue,
            @TempDir Path tempDir)
            throws IOException {
        var filePath = tempDir.resolve("test.txt");
        Files.writeString(filePath, "file content");

        var config = new CommandOptions.Config().withFileOptionPrefix(prefix);
        if (enabled) {
            config.withFileOptionReading();
        }

        var commandOptions =
                CommandOptions.fromPairs(
                        config,
                        "optionName",
                        enabled && optionValue.startsWith(prefix)
                                ? prefix + filePath.toString()
                                : optionValue);

        var actual = commandOptions.getOption("optionName");
        if (expectedValue.equals("file content")) {
            assertTrue(actual.isPresent());
            assertEquals("file content", actual.get());
        } else {
            assertTrue(actual.isPresent());
            assertEquals(expectedValue, actual.get());
        }
    }

    @Test
    void test_extractFilePath_withRootPath(@TempDir Path tempDir) throws IOException {
        var subDir = tempDir.resolve("subdir");
        Files.createDirectories(subDir);
        var fileInSubDir = subDir.resolve("test.txt");
        Files.writeString(fileInSubDir, "content from subdir");

        // Test with relative path resolved against root
        var config = new Config().withFileOptionReading().withFileOptionRoot(() -> tempDir);
        var commandOptions = CommandOptions.fromPairs(config, "optionName", "@subdir/test.txt");

        var result = commandOptions.getOption("optionName");
        assertTrue(result.isPresent());
        assertEquals("content from subdir", result.get());
    }

    @Test
    void test_extractFilePath_withAbsolutePath_ignoresRoot() throws IOException {
        // Create a temp file with absolute path
        var tempFile = Files.createTempFile("absolute-test", ".txt");
        Files.writeString(tempFile, "absolute content");

        var config =
                new Config()
                        .withFileOptionReading()
                        .withFileOptionRoot(() -> Path.of("/nonexistent"));
        var commandOptions = CommandOptions.fromPairs(config, "optionName", "@" + tempFile);

        var result = commandOptions.getOption("optionName");
        assertTrue(result.isPresent());
        // Should read from the absolute path, not the root
        assertEquals("absolute content", result.get());
    }
}
