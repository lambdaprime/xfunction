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

import id.xfunction.Preconditions;
import id.xfunction.function.Unchecked;
import id.xfunction.nio.file.XPaths;
import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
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

    private LinkedHashMap<String, String> options = new LinkedHashMap<>();
    private Config config;

    /**
     * @see #fromArgs(String[]) for creating {@link CommandOptions} from main(String[] args)
     */
    private CommandOptions() {
        this(new Config());
    }

    private CommandOptions(Config config) {
        this.config = config;
    }

    /**
     * Collect command options from array of arguments. Can be used to collect options from "args"
     * which is used inside "main(String[] args)".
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
    public static CommandOptions fromArgs(Config config, String[] args)
            throws ArgumentParsingException {
        var props = new CommandOptions(config);
        String curOption = null;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (curOption != null) {
                String option = curOption;
                curOption = null;
                if (!arg.startsWith("-")) {
                    props.addOption(option, arg);
                    continue;
                }
                props.addOption(option, "");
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
            props.addOption(arg.substring(0, pos), arg.substring(pos + 1));
        }
        if (curOption != null) {
            props.addOption(curOption, "");
        }
        return props;
    }

    /** Similar to {@link #fromArgs(String[])} except uses default {@link Config} settings */
    public static CommandOptions fromArgs(String[] args) throws ArgumentParsingException {
        return fromArgs(new Config(), args);
    }

    /**
     * Collect command options from a {@code .properties} file specified by a {@link Path}.
     *
     * @param propertiesPath the path to a {@code .properties} file to be loaded
     */
    public static CommandOptions fromProperties(Path propertiesPath) throws UncheckedIOException {
        try {
            return fromProperties(Files.readString(propertiesPath));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Collect command options from a properties string.
     *
     * @param properties string of Java {@code .properties}
     */
    public static CommandOptions fromProperties(String properties) throws UncheckedIOException {
        var options = new CommandOptions();
        Properties props =
                new Properties() {
                    @Override
                    public synchronized Object setProperty(String key, String value) {
                        options.addOption(key, value);
                        return super.setProperty(key, value);
                    }

                    @Override
                    public synchronized Object put(Object key, Object value) {
                        options.addOption((String) key, (String) value);
                        return super.put(key, value);
                    }
                };
        try {
            props.load(new StringReader(properties));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return options;
    }

    public static CommandOptions fromPairs(Config config, String... pairs) {
        Preconditions.isTrue(pairs.length % 2 == 0, "pair mismatch");
        var res = new CommandOptions(config);
        for (int i = 0; i < pairs.length; i += 2) res.addOption(pairs[i], pairs[i + 1]);
        return res;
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
        for (Entry<String, String> pair : options.entrySet()) {
            String key = pair.getKey();
            if (!key.startsWith(optionName)) continue;
            String value = pair.getValue();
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
        var actualName = config.aliases.get(name);
        if (actualName != null) {
            options.remove(name);
        } else {
            actualName = name;
        }
        options.put(actualName, value);
    }

    /** Add new options or replace existing. */
    public void addOptions(Map<String, String> options) {
        options.forEach(this::addOption);
    }

    /** Add new options and do not replace existing. */
    public void mergeFromProperties(String properties) throws UncheckedIOException {
        fromProperties(properties).options.entrySet().stream()
                .filter(entry -> !options.containsKey(entry.getKey()))
                .forEach(entry -> options.put(entry.getKey(), entry.getValue()));
    }

    /** Add new options and do not replace existing. */
    public void merge(Path propertiesFile) throws UncheckedIOException {
        try {
            mergeFromProperties(Files.readString(propertiesFile));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Add new options and does not replace existing.
     *
     * <p>Load additional properties from a file whose name is supplied by the {@code
     * propertyFileOption} option and merges them into the current {@link CommandOptions} instance.
     *
     * <p>The option named {@code propertyFileOption} must be present in the command‑line arguments
     * and its value should be a path to a Java {@code .properties} file.
     *
     * @param propertyFileOption the name of the option whose value is the path to a {@code
     *     .properties} file to be loaded
     */
    public void merge(String propertyFileOption) throws UncheckedIOException {
        getOption(propertyFileOption)
                .map(Path::of)
                .map(Unchecked.wrapApply(Files::readString))
                .ifPresent(this::mergeFromProperties);
    }

    @Override
    public String toString() {
        return options.toString();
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
        options.forEach((k, v) -> action.accept(k, v));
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
        return Optional.ofNullable(options.get(optionName))
                .or(() -> Optional.ofNullable(config.aliases.get(optionName)).map(options::get));
    }
}
