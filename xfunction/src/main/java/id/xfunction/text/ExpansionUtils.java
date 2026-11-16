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
package id.xfunction.text;

import id.xfunction.lang.XExec;
import id.xfunction.logging.XLogger;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Expands strings that may include environment variable references or command substitutions.
 *
 * <p>Supports "${env:VAR_NAME}" syntax for environment variables and "$(command)" syntax for shell
 * commands.
 *
 * <p>Example: "hi-${env:USER}" will be expanded to "hi-ubuntu" if USER env var is set to "ubuntu".
 *
 * @author lambdaprime intid@protonmail.com
 */
public class ExpansionUtils {
    private static final XLogger LOGGER = XLogger.getLogger(ExpansionUtils.class);

    private static Pattern ENV_PATTERN = Pattern.compile("\\$\\{env\\:.*\\}");
    private static Pattern COMMAND_PATTERN = Pattern.compile("\\$\\(.*\\)");

    /**
     * Expand variables or commands in a single string
     *
     * <p>Example:
     *
     * <pre>{@code
     * "hi-${env:USER}"
     * }</pre>
     *
     * Will return "hi-ubuntu" if USER env var is set to "ubuntu"
     */
    public String expand(String expansionString, boolean expandVariables, boolean expandCommands) {
        if (expandVariables) expansionString = resolveEnvVariables(expansionString);
        if (expandCommands) expansionString = resolveCommandsVariables(expansionString);
        return expansionString;
    }

    /**
     * Expand variables or commands
     *
     * <p>Example:
     *
     * <pre>{@code
     * Map.of("key1", "hi-${env:USER}",
     *     "key2", "path-$(echo test)");
     * }</pre>
     *
     * Will return new Map where:
     *
     * <ul>
     *   <li>"key1" = "hi-ubuntu"
     *   <li>"key2" = "path-test"
     * </ul>
     */
    public Map<String, String> expand(
            Map<String, String> data, boolean expandVariables, boolean expandCommands) {
        var resolved = new HashMap<String, String>();
        for (var entry : data.entrySet()) {
            resolved.put(entry.getKey(), expand(entry.getValue(), expandVariables, expandCommands));
        }
        return resolved;
    }

    private static String resolveCommandsVariables(String str) {
        var resolved =
                COMMAND_PATTERN
                        .matcher(str)
                        .replaceAll(
                                res -> {
                                    var cmd = res.group().replace("$(", "").replace(")", "");
                                    var exec = new XExec(cmd);
                                    LOGGER.fine(
                                            "resolve command: %s",
                                            Arrays.toString(exec.getCommand()));
                                    var output =
                                            exec.start().stdoutAsync(false).stderrThrow().stdout();
                                    return output;
                                });
        return resolved;
    }

    private static String resolveEnvVariables(String str) {
        var newVal =
                ENV_PATTERN
                        .matcher(str)
                        .replaceAll(
                                res -> {
                                    var varName =
                                            res.group().replace("${env:", "").replace("}", "");
                                    var varVal = System.getenv(varName);
                                    if (varVal == null)
                                        throw new RuntimeException(
                                                String.format(
                                                        "Cannot expand %s, environment variable %s"
                                                                + " is not set",
                                                        str, varName));
                                    return "" + varVal;
                                });
        return newVal;
    }
}
