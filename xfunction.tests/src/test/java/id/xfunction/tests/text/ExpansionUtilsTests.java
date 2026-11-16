/*
 * Copyright 2026 lambdaprime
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
package id.xfunction.tests.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import id.xfunction.text.ExpansionUtils;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * @author lambdaprime intid@protonmail.com
 */
public class ExpansionUtilsTests {
    @Test
    void testResolveAll() {
        // Test with environment variables
        var data = Map.of("key1", "hi-${env:USER}", "key2", "path-$(echo test)");

        var utils = new ExpansionUtils();
        var resolvedData = utils.expand(data, true, true);

        assertEquals("hi-" + System.getenv("USER"), resolvedData.get("key1"));
        assertEquals("path-test", resolvedData.get("key2"));

        assertThrows(
                RuntimeException.class,
                () -> utils.expand("happy-${env:RAND_UNDEFINED}", true, true));
    }
}
