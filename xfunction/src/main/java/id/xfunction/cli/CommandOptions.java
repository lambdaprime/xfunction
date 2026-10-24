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
package id.xfunction.cli;

import id.xfunction.nio.file.XPaths;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Properties;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Provides access to command line options. Options have key-value structure.
 *
 * <p>This class is only relying on thread-safe {@link Properties} and so it is also thread-safe.
 *
 * @author lambdaprime intid@protonmail.com
 */
public class CommandOptions {

    public static class Config {
        private boolean ignoreParsingExceptions;
        private boolean fileOptionEnabled;
        private String fileOptionPrefix = "@";
        private Supplier<Path> fileOptionRoot = () -> Path.of("");
        private Map<String, String> aliases = Map.of();

        /**
         * Allows to support positional arguments which otherwise would cause exception. For example
         * given args string "arg1 arg2 -option val", with {@link #withPositionalArguments()}
         * enabled "arg1", "arg2" will be ignored.
         *
         * <p>Positional arguments validation and processing are not covered by {@link
         * CommandOptions} and needs to be done manually. Positional arguments are considered as not
         * "options".
         */
        public Config withPositionalArguments() {
            return withIgnoreParsingExceptions();
        }

        public Config withIgnoreParsingExceptions() {
            this.ignoreParsingExceptions = true;
            return this;
        }

        /**
         * Enables reading option values from files. When enabled, if an option value starts with
         * the configured file option prefix (e.g., "@/path/to/file"), the actual value is read from
         * the file whose path follows the prefix.
         */
        public Config withFileOptionReading() {
            this.fileOptionEnabled = true;
            return this;
        }

        /**
         * Sets the prefix used to indicate that an option value should be read from a file. Default
         * is "@".
         */
        public Config withFileOptionPrefix(String prefix) {
            this.fileOptionPrefix = prefix;
            return this;
        }

        /**
         * Root folder provider against which relative file option paths are resolved. If not set,
         * relative paths are resolved against the JVM current working directory. Absolute paths are
         * always used as-is.
         */
        public Config withFileOptionRoot(Supplier<Path> fileOptionRoot) {
            this.fileOptionRoot = fileOptionRoot;
            return this;
        }

        /**
         * Sets aliases for option names.
         *
         * <p>When an option is requested via {@link #getOption(String)}, if the option name is not
         * found in the primary options, the aliases map is consulted to find a matching alias. This
         * allows supporting alternative names for the same option. For example, if aliases contains
         * {"output": "o"}, then both "-output val" and "-o val" will set the same option value.
         */
        public Config withAliases(Map<String, String> aliases) {
            this.aliases = aliases;
            return this;
        }
    }

    private Properties options;
    private Config config;

    /**
     * @see #collectOptions(String[]) for creating {@link CommandOptions} from main(String[] args)
     */
    public CommandOptions(Properties options) {
        this(options, new Config());
    }

    public CommandOptions(Properties options, Config config) {
        this.options = options;
        this.config = config;
    }

    /**
     * Collect command options from list of arguments. Can be used with main(String[] args)
     *
     * <p>Each option may have zero or one argument.
     *
     * <p>If option has no argument then it is added with an empty string as a value.
     *
     * <p>Each option inside args should start from "-", or "--".
     *
     * <p>Options may accept arguments in one of the following ways: -option arg, -option=arg
     *
     * <p>When options are collected then leading "-" is removed.
     */
    public static CommandOptions collectOptions(Config config, String[] args)
            throws ArgumentParsingException {
        Properties props = new Properties();
        String curOption = null;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (curOption != null) {
                String option = curOption;
                curOption = null;
                if (!arg.startsWith("-")) {
                    props.put(option, arg);
                    continue;
                }
                props.put(option, "");
            }
            if (!arg.startsWith("-")) {
                if (config.ignoreParsingExceptions) continue;
                throw new ArgumentParsingException(
                        "Option \'"
                                + arg
                                + "\" is not recognized. Options should be specified as a key-value"
                                + " pair: \"-option value\" or \"-option=value\"");
            }
            arg = arg.replaceAll("^-+", "");
            int pos = arg.indexOf('=');
            if (pos == -1) {
                curOption = arg;
                continue;
            }
            props.put(arg.subSequence(0, pos), arg.substring(pos + 1));
        }
        if (curOption != null) {
            props.put(curOption, "");
        }
        return new CommandOptions(props, config);
    }

    /** Similar to {@link #collectOptions(String[])} except uses default {@link Config} settings */
    public static CommandOptions collectOptions(String[] args) throws ArgumentParsingException {
        return collectOptions(new Config(), args);
    }

    /**
     * If given option is not available it throws {@link ArgumentParsingException} with missing
     * option name.
     *
     * <p>It is recommended to catch {@link ArgumentParsingException} in the main() function itself
     * and show user usage information.
     */
    public String getRequiredOption(String optionName) throws ArgumentParsingException {
        var val = getProperty(optionName).orElse(null);
        if (val == null)
            throw new ArgumentParsingException(
                    "Command-line option \"-" + optionName + "\" is missing");
        return val;
    }

    /**
     * Returns the value of the specified option.
     *
     * <p>If file option reading is enabled via {@link Config#withFileOptionReading()} and the
     * option value starts with the configured prefix (default "@"), the actual value is read from
     * the file specified by the remaining part of the string (e.g., "@/path/to/file").
     *
     * @param optionName the name of the option to retrieve
     * @return an {@link Optional} containing the option value, or empty if the option is not
     *     present
     */
    public Optional<String> getOption(String optionName) {
        return getProperty(optionName)
                .map(
                        value -> {
                            if (!isFileReference(value)) return value;
                            var filePath = extractFilePath(value);
                            try {
                                return Files.readString(filePath);
                            } catch (IOException e) {
                                throw new RuntimeException(
                                        "Failed to read option value from file: " + filePath, e);
                            }
                        });
    }

    /** Command line options options may be optional, use this method to obtain them. */
    public Optional<Integer> getOptionInt(String optionName) {
        return getProperty(optionName).map(Integer::parseInt);
    }

    /** Command line options options may be optional, use this method to obtain them. */
    public Optional<Double> getOptionDouble(String optionName) {
        return getProperty(optionName).map(Double::parseDouble);
    }

    /** Command line options options may be optional, use this method to obtain them. */
    public Optional<Duration> getOptionMillis(String optionName) {
        return getProperty(optionName).map(Integer::parseInt).map(Duration::ofMillis);
    }

    /** Command line options options may be optional, use this method to obtain them. */
    public Optional<Path> getOptionPath(String optionName) {
        return getProperty(optionName).map(XPaths::resolveHome);
    }

    /**
     * Return list value.
     *
     * <p>List can be provided in any of the following forms:
     *
     * <ol>
     *   <li>separated by commas: val1,val2,...,valN
     *   <li>from the file: in such case the option value format is "@/path/to/file/list"
     * </ol>
     */
    public List<String> getOptionList(String optionName) {
        var option = getProperty(optionName).orElse(null);
        if (option == null) return List.of();
        if (isFileReference(option)) {
            var filePath = extractFilePath(option);
            try {
                return Files.readAllLines(filePath).stream().collect(Collectors.toList());
            } catch (IOException e) {
                throw new RuntimeException("Failed to read " + filePath, e);
            }
        } else {
            return Arrays.stream(option.split(",")).collect(Collectors.toList());
        }
    }

    /**
     * Return map value.
     *
     * <p>Map can be provided in any of the following forms:
     *
     * <ol>
     *   <li>through options which share common {optionName} prefix: -my.map.key1=val1
     *       -my.map.key2=val2 &lt;...> -my.map.keyN=valN
     * </ol>
     *
     * @param optionName defines common prefix
     */
    public Map<String, String> getOptionMap(String optionName, boolean isRequired) {
        var map = new LinkedHashMap<String, String>();
        for (Entry<Object, Object> pair : options.entrySet()) {
            String key = (String) pair.getKey();
            if (!key.startsWith(optionName)) continue;
            String value = (String) pair.getValue();
            map.put(key.substring(optionName.length()), value);
        }
        return map;
    }

    /**
     * Check if optionName is set to "true"
     *
     * <p>Two forms are allowed:
     *
     * <ol>
     *   <li>-optionName
     *   <li>-optionName=true
     * </ol>
     */
    public boolean isOptionTrue(String optionName) {
        return getOption(optionName)
                .map(String::toLowerCase)
                .filter(Predicate.isEqual("true").or(Predicate.isEqual("")))
                .isPresent();
    }

    /** Add new option or replace existing */
    public void addOption(String name, boolean value) {
        addOption(name, "" + value);
    }

    public int size() {
        return options.size();
    }

    /** Add new option or replace existing */
    public void addOption(String name, String value) {
        options.put(name, value);
    }

    /**
     * Add new options or replace existing.
     *
     * @throws IOException
     */
    public void addOptions(String properties) throws IOException {
        Properties props = new Properties();
        props.load(new StringReader(properties));
        options.putAll(props);
    }

    /** Add new options or replace existing. */
    public void addOptions(Map<String, String> options) {
        options.forEach(this::addOption);
    }

    @Override
    public String toString() {
        return options.toString();
    }

    /**
     * Load additional properties from a file whose name is supplied by the {@code
     * propertyFileOption} option and merges them into the current {@link CommandOptions} instance.
     *
     * <p>The option named {@code propertyFileOption} must be present in the command‑line arguments
     * and its value should be a path to a Java {@code .properties} file. If the option is missing
     * or the file cannot be read, a {@link RuntimeException} is thrown.
     *
     * <p>When the file is successfully loaded, every key/value pair found in it is added to the
     * internal {@code Properties} object of this {@code CommandOptions}. Existing properties are
     * overwritten by the new values.
     *
     * @param propertyFileOption the name of the option whose value is the path to a {@code
     *     .properties} file to be loaded
     * @throws IllegalArgumentException if {@code propertyFileOption} is {@code null} or empty
     * @throws RuntimeException if the specified file cannot be opened or an I/O error occurs while
     *     loading it
     */
    public void populateFromFile(String propertyFileOption) {
        getOption(propertyFileOption)
                .ifPresent(
                        propertyFile -> {
                            var props = new Properties();
                            try (var in = new FileInputStream(propertyFile)) {
                                props.load(in);
                            } catch (IOException e) {
                                throw new RuntimeException(
                                        "Failed to load property file: " + propertyFile, e);
                            }
                            options.putAll(props);
                        });
    }

    /**
     * Iterates over the command line options and applies the given action to each key-value pair.
     *
     * <p>This method provides a way to process all command line options in a functional style. The
     * action is applied to each entry in the internal {@link Properties} object, where:
     *
     * <ul>
     *   <li>the key is the option name (without the leading "-")
     *   <li>the value is the option value
     * </ul>
     *
     * @param action the action to be performed for each key-value pair. The action's {@code accept}
     *     method must not throw a checked exception.
     * @throws NullPointerException if the specified action is null
     */
    public void forEach(BiConsumer<String, String> action) {
        options.forEach((k, v) -> action.accept((String) k, (String) v));
    }

    /** Determines if a value is a file reference (starts with the file option prefix). */
    private boolean isFileReference(String value) {
        return config.fileOptionEnabled
                && value != null
                && value.startsWith(config.fileOptionPrefix);
    }

    /** Extracts the file path from a value that starts with the file option prefix. */
    private Path extractFilePath(String value) {
        String pathStr = value.substring(config.fileOptionPrefix.length());
        Path path = XPaths.resolveHome(pathStr);
        if (!path.isAbsolute()) {
            return config.fileOptionRoot.get().resolve(path);
        }
        return path;
    }

    /**
     * Gets the property value for the given option name, checking both the primary options and
     * aliases.
     */
    private Optional<String> getProperty(String optionName) {
        return Optional.ofNullable(options.getProperty(optionName))
                .or(
                        () ->
                                Optional.ofNullable(config.aliases.get(optionName))
                                        .map(options::getProperty));
    }
}
