/*
 * Copyright 2021 lambdaprime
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
package id.xfunction.tests.nio.file;

import static org.junit.jupiter.api.Assertions.assertEquals;

import id.xfunction.nio.file.XFiles;
import id.xfunction.nio.file.XPaths;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

public class XPathsTests {

    @Test
    public void test_copyRecursively() throws IOException {
        assertEquals("[, null]", Arrays.toString(XPaths.splitFileName("")));
        assertEquals("[.file, null]", Arrays.toString(XPaths.splitFileName(".file")));
        assertEquals("[file, ext]", Arrays.toString(XPaths.splitFileName("file.ext")));
        assertEquals("[file.ext, jpg]", Arrays.toString(XPaths.splitFileName("file.ext.jpg")));
    }

    @Test
    public void test_append() throws IOException {
        Path tmpFolder = XFiles.TEMP_FOLDER.get();
        assertEquals(
                tmpFolder.resolve("a-cropped.png"),
                XPaths.appendToFileName(tmpFolder.resolve("a.png"), "-cropped"));
        assertEquals(
                tmpFolder.resolve("a-cropped"),
                XPaths.appendToFileName(tmpFolder.resolve("a"), "-cropped"));
        assertEquals(
                tmpFolder.resolve("a.png-cropped"),
                XPaths.appendToFullFileName(tmpFolder.resolve("a.png"), "-cropped"));
        assertEquals(
                "a.png-cropped",
                XPaths.appendToFullFileName(Paths.get("a.png"), "-cropped").toString());
    }

    @ParameterizedTest
    @CsvSource({
        "/tmp/a/b/c.txt, /tmp/x/y/z.txt, 0",
        "/tmp/a/b/c.txt, /tmp/x/y/c.txt, 1",
        "/tmp/a/b/c/d.txt, /tmp/x/y/c/d.txt, 2",
        "/tmp/a/b/c.txt, /tmp/x/y/z/b/c.txt, 2",
        "/tmp/a/b/c.txt, /tmp/a/b/c.txt, 4",
        "/, /, 0",
        " , , 0",
        "/a/b/c/d.txt, /x/y/z/d.txt, 1",
        "/tmp/a/b/c, /tmp/x/y/b/c, 2",
        "a.txt, b.txt, 0",
        "a.txt, a.txt, 1",
        "/tmp/file.txt, /tmp/other.txt, 0",
        "/tmp/folder1, /tmp/folder2, 0"
    })
    public void test_getCommonPostfixLength(String path1, String path2, int expected) {
        assertEquals(
                expected,
                XPaths.getCommonPostfixLength(
                        Path.of(path1 == null ? "" : path1), Path.of(path2 == null ? "" : path2)));
    }
}
