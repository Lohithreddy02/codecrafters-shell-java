import java.util.Scanner;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

public class Main {

    static class BackgroundJob {
        int jobId;
        long pid;
        String command;
        Process process;

        BackgroundJob(int jobId, long pid, String command, Process process) {
            this.jobId = jobId;
            this.pid = pid;
            this.command = command;
            this.process = process;
        }
    }

    private static final List<BackgroundJob> backgroundJobs = new ArrayList<>();
    private static int nextJobId = 1;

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

    List<String> cleanParts = new ArrayList<>();
    String stdoutRedirectFile = null;
    boolean stdoutAppend = false;
    String stderrRedirectFile = null;
    boolean stderrAppend = false;

    for (int i = 0; i < parts.size(); i++) {
        String part = parts.get(i);
        if (part.equals(">") || part.equals("1>")) {
            if (i + 1 < parts.size()) {
                stdoutRedirectFile = parts.get(i + 1);
                stdoutAppend = false;
                i++;
            } else {
                cleanParts.add(part);
            }
        } else if (part.equals(">>") || part.equals("1>>")) {
            if (i + 1 < parts.size()) {
                stdoutRedirectFile = parts.get(i + 1);
                stdoutAppend = true;
                i++;
            } else {
                cleanParts.add(part);
            }
        } else if (part.equals("2>")) {
            if (i + 1 < parts.size()) {
                stderrRedirectFile = parts.get(i + 1);
                stderrAppend = false;
                i++;
            } else {
                cleanParts.add(part);
            }
        } else if (part.equals("2>>")) {
            if (i + 1 < parts.size()) {
                stderrRedirectFile = parts.get(i + 1);
                stderrAppend = true;
                i++;
            } else {
                cleanParts.add(part);
            }
        } else {
            cleanParts.add(part);
        }
    }

    boolean isBackground = false;
    if (!cleanParts.isEmpty() && cleanParts.get(cleanParts.size() - 1).equals("&")) {
        isBackground = true;
        cleanParts.remove(cleanParts.size() - 1);
    }

    if (cleanParts.isEmpty()) {
        continue;
    }

    File stdoutFileObj = null;
    if (stdoutRedirectFile != null) {
        File f = new File(stdoutRedirectFile);
        if (!f.isAbsolute()) {
            f = new File(currentDirectory, stdoutRedirectFile);
        }
        stdoutFileObj = f;
    }

    File stderrFileObj = null;
    if (stderrRedirectFile != null) {
        File f = new File(stderrRedirectFile);
        if (!f.isAbsolute()) {
            f = new File(currentDirectory, stderrRedirectFile);
        }
        stderrFileObj = f;
    }

    PrintStream originalOut = System.out;
    PrintStream originalErr = System.err;
    PrintStream stdoutPs = null;
    PrintStream stderrPs = null;

    try {
        if (stdoutFileObj != null) {
            stdoutPs = new PrintStream(new FileOutputStream(stdoutFileObj, stdoutAppend));
            System.setOut(stdoutPs);
        }
        if (stderrFileObj != null) {
            stderrPs = new PrintStream(new FileOutputStream(stderrFileObj, stderrAppend));
            System.setErr(stderrPs);
        }

        String command = cleanParts.get(0);

        if (command.equals("exit")) {
            break;
        }

        else if (command.equals("echo")) {

            StringBuilder output = new StringBuilder();

            for (int i = 1; i < cleanParts.size(); i++) {
                if (i > 1) {
                    output.append(" ");
                }
                output.append(cleanParts.get(i));
            }

            System.out.println(output);
        }

        else if (command.equals("pwd")) {
            System.out.println(currentDirectory.getCanonicalPath());
        }

        else if (command.equals("cd")) {

            if (cleanParts.size() < 2) {
                continue;
            }

            String path = cleanParts.get(1);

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
        else if (command.equals("jobs")) {
            List<BackgroundJob> jobsToDisplay = new ArrayList<>();
            List<BackgroundJob> toRemove = new ArrayList<>();
            for (BackgroundJob job : backgroundJobs) {
                jobsToDisplay.add(job);
                if (!job.process.isAlive()) {
                    toRemove.add(job);
                }
            }
            int n = jobsToDisplay.size();
            for (int i = 0; i < n; i++) {
                BackgroundJob job = jobsToDisplay.get(i);
                char marker = ' ';
                if (i == n - 1) {
                    marker = '+';
                } else if (i == n - 2) {
                    marker = '-';
                }
                if (job.process.isAlive()) {
                    System.out.printf("[%d]%c  %-24s%s &%n", job.jobId, marker, "Running", job.command);
                } else {
                    System.out.printf("[%d]%c  %-24s%s%n", job.jobId, marker, "Done", job.command);
                }
            }
            backgroundJobs.removeAll(toRemove);
        }

        else if (command.equals("type")) {

            if (cleanParts.size() < 2) {
                continue;
            }

            String cmd = cleanParts.get(1);

            if (cmd.equals("echo") ||
                cmd.equals("exit") ||
                cmd.equals("type") ||
                cmd.equals("pwd") ||
                cmd.equals("cd") ||
                cmd.equals("jobs")) {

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

                for (int i = 1; i < cleanParts.size(); i++) {
                    processArgs.add(cleanParts.get(i));
                }

                ProcessBuilder pb =
                    new ProcessBuilder(processArgs);

                pb.directory(currentDirectory);

                if (stdoutFileObj != null) {
                    if (stdoutAppend) {
                        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(stdoutFileObj));
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.to(stdoutFileObj));
                    }
                } else {
                    pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                }

                if (stderrFileObj != null) {
                    if (stderrAppend) {
                        pb.redirectError(ProcessBuilder.Redirect.appendTo(stderrFileObj));
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.to(stderrFileObj));
                    }
                } else {
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                }

                pb.redirectInput(ProcessBuilder.Redirect.INHERIT);

                Process process = pb.start();
                if (isBackground) {
                    int jobId = nextJobId++;
                    long pid = process.pid();
                    System.out.println("[" + jobId + "] " + pid);
                    String cmdString = String.join(" ", cleanParts);
                    backgroundJobs.add(new BackgroundJob(jobId, pid, cmdString, process));
                } else {
                    process.waitFor();
                }

            } else {
                System.out.println(
                    command + ": command not found"
                );
            }
        }

    } catch (Exception e) {
        originalErr.println(e.getMessage());
    } finally {
        if (stdoutPs != null) {
            stdoutPs.close();
        }
        if (stderrPs != null) {
            stderrPs.close();
        }
        System.setOut(originalOut);
        System.setErr(originalErr);
    }
}

        scanner.close();
    }
}
