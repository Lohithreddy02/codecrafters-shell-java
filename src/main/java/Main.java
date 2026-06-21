import java.util.Scanner;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

public class Main {

    private static List<String> parseArguments(String input) {
        List<String> args = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (inSingleQuote) {
                if (ch == '\'') {
                    inSingleQuote = false;
                } else {
                    current.append(ch);
                }
            }
            else if (inDoubleQuote) {
                if (ch == '\\') {
                    if (i + 1 < input.length()) {
                        char next = input.charAt(i + 1);

                        if (next == '"' || next == '\\') {
                            current.append(next);
                            i++;
                        } else {
                            current.append('\\');
                        }
                    } else {
                        current.append('\\');
                    }
                }
                else if (ch == '"') {
                    inDoubleQuote = false;
                }
                else {
                    current.append(ch);
                }
            }
            else {
                if (ch == '\'') {
                    inSingleQuote = true;
                }
                else if (ch == '"') {
                    inDoubleQuote = true;
                }
                else if (ch == '\\') {
                    if (i + 1 < input.length()) {
                        current.append(input.charAt(i + 1));
                        i++;
                    }
                }
                else if (Character.isWhitespace(ch)) {
                    if (current.length() > 0) {
                        args.add(current.toString());
                        current.setLength(0);
                    }
                }
                else {
                    current.append(ch);
                }
            }
        }

        if (current.length() > 0) {
            args.add(current.toString());
        }

        return args;
    }

    private static File findExecutable(String command) {
        String pathEnv = System.getenv("PATH");
        String[] paths = pathEnv.split(File.pathSeparator);

        for (String path : paths) {
            File file = new File(path, command);

            if (file.exists() && file.isFile() && file.canExecute()) {
                return file;
            }
        }

        return null;
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        File currentDirectory = new File(System.getProperty("user.dir"));

        while (true) {
    System.out.print("$ ");

    String input = scanner.nextLine();

    List<String> parts = parseArguments(input);

    if (parts.isEmpty()) {
        continue;
    }

    String redirectFile = null;
    int redirectIndex = -1;

    for (int i = 0; i < parts.size(); i++) {
        if (parts.get(i).equals(">") || parts.get(i).equals("1>")) {
            redirectIndex = i;
            if (i + 1 < parts.size()) {
                redirectFile = parts.get(i + 1);
            }
            break;
        }
    }

    if (redirectIndex != -1) {
        parts = new ArrayList<>(parts.subList(0, redirectIndex));
    }

    PrintStream originalOut = System.out;

    if (redirectFile != null) {
        System.setOut(
            new PrintStream(
                new FileOutputStream(redirectFile, false)
            )
        );
    }

    try {

        String command = parts.get(0);

        if (command.equals("exit")) {
            break;
        }

        else if (command.equals("echo")) {

            StringBuilder output = new StringBuilder();

            for (int i = 1; i < parts.size(); i++) {
                if (i > 1) {
                    output.append(" ");
                }
                output.append(parts.get(i));
            }

            System.out.println(output);
        }

        else if (command.equals("pwd")) {
            System.out.println(currentDirectory.getCanonicalPath());
        }

        else if (command.equals("cd")) {

            if (parts.size() < 2) {
                continue;
            }

            String path = parts.get(1);

            File newDir;

            if (path.equals("~")) {
                newDir = new File(System.getenv("HOME"));
            }
            else if (path.startsWith("/")) {
                newDir = new File(path);
            }
            else {
                newDir = new File(currentDirectory, path);
            }

            if (newDir.exists() && newDir.isDirectory()) {
                currentDirectory = newDir.getCanonicalFile();
            } else {
                System.err.println(
                    "cd: " + path + ": No such file or directory"
                );
            }
        }

        else if (command.equals("type")) {

            if (parts.size() < 2) {
                continue;
            }

            String cmd = parts.get(1);

            if (cmd.equals("echo") ||
                cmd.equals("exit") ||
                cmd.equals("type") ||
                cmd.equals("pwd") ||
                cmd.equals("cd")) {

                System.out.println(cmd + " is a shell builtin");
            }
            else {

                File executable = findExecutable(cmd);

                if (executable != null) {
                    System.out.println(
                        cmd + " is " + executable.getAbsolutePath()
                    );
                }
                else {
                    System.out.println(cmd + ": not found");
                }
            }
        }

        else {

            File executable = findExecutable(command);

            if (executable != null) {

                List<String> processArgs = new ArrayList<>();
                processArgs.add(command);

                for (int i = 1; i < parts.size(); i++) {
                    processArgs.add(parts.get(i));
                }

                ProcessBuilder pb =
                    new ProcessBuilder(processArgs);

                pb.directory(currentDirectory);

                if (redirectFile != null) {
                    pb.redirectOutput(
                        new File(redirectFile)
                    );
                    pb.redirectError(
                        ProcessBuilder.Redirect.INHERIT
                    );
                }
                else {
                    pb.inheritIO();
                }

                Process process = pb.start();
                process.waitFor();

            } else {
                System.out.println(
                    command + ": command not found"
                );
            }
        }

    } finally {

        if (redirectFile != null) {
            System.out.flush();
            System.setOut(originalOut);
        }
    }
}

        scanner.close();
    }
}