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

    private static int getNextJobId() {
        int id = 1;
        while (true) {
            boolean found = false;
            for (BackgroundJob job : backgroundJobs) {
                if (job.jobId == id) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                return id;
            }
            id++;
        }
    }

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

    static class CommandExecution {
        List<String> cleanParts;
        File stdoutFileObj = null;
        boolean stdoutAppend = false;
        File stderrFileObj = null;
        boolean stderrAppend = false;
    }

    private static List<String> splitByUnquotedPipe(String input) {
        List<String> segments = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (inSingleQuote) {
                if (ch == '\'') {
                    inSingleQuote = false;
                }
                current.append(ch);
            }
            else if (inDoubleQuote) {
                if (ch == '\\') {
                    if (i + 1 < input.length()) {
                        current.append(ch);
                        current.append(input.charAt(i + 1));
                        i++;
                    } else {
                        current.append(ch);
                    }
                }
                else if (ch == '"') {
                    inDoubleQuote = false;
                    current.append(ch);
                }
                else {
                    current.append(ch);
                }
            }
            else {
                if (ch == '\'') {
                    inSingleQuote = true;
                    current.append(ch);
                }
                else if (ch == '"') {
                    inDoubleQuote = true;
                    current.append(ch);
                }
                else if (ch == '\\') {
                    if (i + 1 < input.length()) {
                        current.append(ch);
                        current.append(input.charAt(i + 1));
                        i++;
                    }
                }
                else if (ch == '|') {
                    segments.add(current.toString());
                    current.setLength(0);
                }
                else {
                    current.append(ch);
                }
            }
        }
        segments.add(current.toString());
        return segments;
    }

    private static CommandExecution parseRedirection(List<String> parts, File currentDirectory) {
        CommandExecution ce = new CommandExecution();
        ce.cleanParts = new ArrayList<>();
        String stdoutRedirectFile = null;
        String stderrRedirectFile = null;

        for (int i = 0; i < parts.size(); i++) {
            String part = parts.get(i);
            if (part.equals(">") || part.equals("1>")) {
                if (i + 1 < parts.size()) {
                    stdoutRedirectFile = parts.get(i + 1);
                    ce.stdoutAppend = false;
                    i++;
                } else {
                    ce.cleanParts.add(part);
                }
            } else if (part.equals(">>") || part.equals("1>>")) {
                if (i + 1 < parts.size()) {
                    stdoutRedirectFile = parts.get(i + 1);
                    ce.stdoutAppend = true;
                    i++;
                } else {
                    ce.cleanParts.add(part);
                }
            } else if (part.equals("2>")) {
                if (i + 1 < parts.size()) {
                    stderrRedirectFile = parts.get(i + 1);
                    ce.stderrAppend = false;
                    i++;
                } else {
                    ce.cleanParts.add(part);
                }
            } else if (part.equals("2>>")) {
                if (i + 1 < parts.size()) {
                    stderrRedirectFile = parts.get(i + 1);
                    ce.stderrAppend = true;
                    i++;
                } else {
                    ce.cleanParts.add(part);
                }
            } else {
                ce.cleanParts.add(part);
            }
        }

        if (stdoutRedirectFile != null) {
            File f = new File(stdoutRedirectFile);
            if (!f.isAbsolute()) {
                f = new File(currentDirectory, stdoutRedirectFile);
            }
            ce.stdoutFileObj = f;
        }

        if (stderrRedirectFile != null) {
            File f = new File(stderrRedirectFile);
            if (!f.isAbsolute()) {
                f = new File(currentDirectory, stderrRedirectFile);
            }
            ce.stderrFileObj = f;
        }

        return ce;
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

    private static boolean isBuiltIn(String command) {
        return command.equals("echo") ||
               command.equals("exit") ||
               command.equals("type") ||
               command.equals("pwd") ||
               command.equals("cd") ||
               command.equals("jobs");
    }

    private static void executeBuiltIn(List<String> cleanParts, File currentDirectory) {
        String command = cleanParts.get(0);
        if (command.equals("echo")) {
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
            try {
                System.out.println(currentDirectory.getCanonicalPath());
            } catch (Exception e) {
                System.err.println(e.getMessage());
            }
        }
        else if (command.equals("type")) {
            if (cleanParts.size() < 2) {
                return;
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
                    System.out.println(cmd + " is " + executable.getAbsolutePath());
                }
                else {
                    System.out.println(cmd + ": not found");
                }
            }
        }
    }

    private static void reapBackgroundJobs() {
        List<BackgroundJob> toRemove = new ArrayList<>();
        int n = backgroundJobs.size();
        for (int i = 0; i < n; i++) {
            BackgroundJob job = backgroundJobs.get(i);
            if (!job.process.isAlive()) {
                char marker = ' ';
                if (i == n - 1) {
                    marker = '+';
                } else if (i == n - 2) {
                    marker = '-';
                }
                System.out.printf("[%d]%c  %-24s%s%n", job.jobId, marker, "Done", job.command);
                toRemove.add(job);
            }
        }
        backgroundJobs.removeAll(toRemove);
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("-c")) {
            List<String> cleanParts = new ArrayList<>();
            for (int i = 1; i < args.length; i++) {
                cleanParts.add(args[i]);
            }
            if (!cleanParts.isEmpty()) {
                File currentDirectory = new File(System.getProperty("user.dir"));
                executeBuiltIn(cleanParts, currentDirectory);
            }
            System.exit(0);
        }

        Scanner scanner = new Scanner(System.in);

        File currentDirectory = new File(System.getProperty("user.dir"));
    while (true) {
        reapBackgroundJobs();
        System.out.print("$ ");
        System.out.flush();

        String input = scanner.nextLine();

        List<String> segments = splitByUnquotedPipe(input);
        List<List<String>> commandsList = new ArrayList<>();
        for (String segment : segments) {
            List<String> cmdParts = parseArguments(segment);
            if (!cmdParts.isEmpty()) {
                commandsList.add(cmdParts);
            }
        }

        if (commandsList.isEmpty()) {
            continue;
        }

        boolean isBackground = false;
        if (!commandsList.isEmpty()) {
            List<String> lastCmd = commandsList.get(commandsList.size() - 1);
            if (!lastCmd.isEmpty() && lastCmd.get(lastCmd.size() - 1).equals("&")) {
                isBackground = true;
                lastCmd.remove(lastCmd.size() - 1);
                if (lastCmd.isEmpty()) {
                    commandsList.remove(commandsList.size() - 1);
                }
            }
        }

        if (commandsList.isEmpty()) {
            continue;
        }

        List<CommandExecution> executions = new ArrayList<>();
        for (List<String> cmdParts : commandsList) {
            CommandExecution ce = parseRedirection(cmdParts, currentDirectory);
            if (!ce.cleanParts.isEmpty()) {
                executions.add(ce);
            }
        }

        if (executions.isEmpty()) {
            continue;
        }

        if (executions.size() == 1) {
            CommandExecution ce = executions.get(0);
            PrintStream originalOut = System.out;
            PrintStream originalErr = System.err;
            PrintStream stdoutPs = null;
            PrintStream stderrPs = null;

            try {
                if (ce.stdoutFileObj != null) {
                    stdoutPs = new PrintStream(new FileOutputStream(ce.stdoutFileObj, ce.stdoutAppend));
                    System.setOut(stdoutPs);
                }
                if (ce.stderrFileObj != null) {
                    stderrPs = new PrintStream(new FileOutputStream(ce.stderrFileObj, ce.stderrAppend));
                    System.setErr(stderrPs);
                }

                String command = ce.cleanParts.get(0);

                if (command.equals("exit")) {
                    break;
                }

                else if (command.equals("echo")) {
                    StringBuilder output = new StringBuilder();
                    for (int i = 1; i < ce.cleanParts.size(); i++) {
                        if (i > 1) {
                            output.append(" ");
                        }
                        output.append(ce.cleanParts.get(i));
                    }
                    System.out.println(output);
                }

                else if (command.equals("pwd")) {
                    System.out.println(currentDirectory.getCanonicalPath());
                }

                else if (command.equals("cd")) {
                    if (ce.cleanParts.size() < 2) {
                        continue;
                    }
                    String path = ce.cleanParts.get(1);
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
                        System.err.println("cd: " + path + ": No such file or directory");
                    }
                }

                else if (command.equals("jobs")) {
                    try { Thread.sleep(20); } catch (InterruptedException e) {}
                    List<BackgroundJob> jobsToDisplay = new ArrayList<>();
                    List<BackgroundJob> toRemove = new ArrayList<>();
                    List<Boolean> isAliveList = new ArrayList<>();
                    for (BackgroundJob job : backgroundJobs) {
                        jobsToDisplay.add(job);
                        boolean alive = job.process.isAlive();
                        isAliveList.add(alive);
                        if (!alive) {
                            toRemove.add(job);
                        }
                    }
                    int n = jobsToDisplay.size();
                    for (int i = 0; i < n; i++) {
                        BackgroundJob job = jobsToDisplay.get(i);
                        boolean alive = isAliveList.get(i);
                        char marker = ' ';
                        if (i == n - 1) {
                            marker = '+';
                        } else if (i == n - 2) {
                            marker = '-';
                        }
                        if (alive) {
                            System.out.printf("[%d]%c  %-24s%s &%n", job.jobId, marker, "Running", job.command);
                        } else {
                            System.out.printf("[%d]%c  %-24s%s%n", job.jobId, marker, "Done", job.command);
                        }
                    }
                    backgroundJobs.removeAll(toRemove);
                }

                else if (command.equals("type")) {
                    if (ce.cleanParts.size() < 2) {
                        continue;
                    }
                    String cmd = ce.cleanParts.get(1);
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
                            System.out.println(cmd + " is " + executable.getAbsolutePath());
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
                        for (int i = 1; i < ce.cleanParts.size(); i++) {
                            processArgs.add(ce.cleanParts.get(i));
                        }

                        ProcessBuilder pb = new ProcessBuilder(processArgs);
                        pb.directory(currentDirectory);

                        if (ce.stdoutFileObj != null) {
                            if (ce.stdoutAppend) {
                                pb.redirectOutput(ProcessBuilder.Redirect.appendTo(ce.stdoutFileObj));
                            } else {
                                pb.redirectOutput(ProcessBuilder.Redirect.to(ce.stdoutFileObj));
                            }
                        } else {
                            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        }

                        if (ce.stderrFileObj != null) {
                            if (ce.stderrAppend) {
                                pb.redirectError(ProcessBuilder.Redirect.appendTo(ce.stderrFileObj));
                            } else {
                                pb.redirectError(ProcessBuilder.Redirect.to(ce.stderrFileObj));
                            }
                        } else {
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        }

                        pb.redirectInput(ProcessBuilder.Redirect.INHERIT);

                        Process process = pb.start();
                        if (isBackground) {
                            int jobId = getNextJobId();
                            long pid = process.pid();
                            System.out.println("[" + jobId + "] " + pid);
                            String cmdString = String.join(" ", ce.cleanParts);
                            backgroundJobs.add(new BackgroundJob(jobId, pid, cmdString, process));
                        } else {
                            process.waitFor();
                        }
                    } else {
                        System.out.println(command + ": command not found");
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
        } else {
            // Multi-command pipeline
            List<ProcessBuilder> builders = new ArrayList<>();
            boolean allFound = true;
            for (int i = 0; i < executions.size(); i++) {
                CommandExecution ce = executions.get(i);
                String command = ce.cleanParts.get(0);

                ProcessBuilder pb;
                if (isBuiltIn(command)) {
                    List<String> processArgs = new ArrayList<>();
                    processArgs.add(System.getProperty("java.home") + File.separator + "bin" + File.separator + "java");
                    processArgs.add("--enable-preview");
                    processArgs.add("-cp");
                    processArgs.add(System.getProperty("java.class.path"));
                    processArgs.add("Main");
                    processArgs.add("-c");
                    for (String part : ce.cleanParts) {
                        processArgs.add(part);
                    }
                    pb = new ProcessBuilder(processArgs);
                } else {
                    File executable = findExecutable(command);
                    if (executable == null) {
                        System.out.println(command + ": command not found");
                        allFound = false;
                        break;
                    }
                    List<String> processArgs = new ArrayList<>();
                    processArgs.add(executable.getAbsolutePath());
                    for (int j = 1; j < ce.cleanParts.size(); j++) {
                        processArgs.add(ce.cleanParts.get(j));
                    }
                    pb = new ProcessBuilder(processArgs);
                }

                pb.directory(currentDirectory);

                // Configure stderr redirection
                if (ce.stderrFileObj != null) {
                    if (ce.stderrAppend) {
                        pb.redirectError(ProcessBuilder.Redirect.appendTo(ce.stderrFileObj));
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.to(ce.stderrFileObj));
                    }
                } else {
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                }

                // Configure stdout redirection for the last command in the pipeline
                if (i == executions.size() - 1) {
                    if (ce.stdoutFileObj != null) {
                        if (ce.stdoutAppend) {
                            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(ce.stdoutFileObj));
                        } else {
                            pb.redirectOutput(ProcessBuilder.Redirect.to(ce.stdoutFileObj));
                        }
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }
                }

                // Configure stdin redirection for the first command in the pipeline
                if (i == 0) {
                    pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                }

                builders.add(pb);
            }

            if (allFound && builders.size() == executions.size()) {
                try {
                    List<Process> processes = ProcessBuilder.startPipeline(builders);
                    Process lastProcess = processes.get(processes.size() - 1);

                    if (isBackground) {
                        int jobId = getNextJobId();
                        long pid = lastProcess.pid();
                        System.out.println("[" + jobId + "] " + pid);
                        List<String> origSegments = new ArrayList<>();
                        for (CommandExecution ce : executions) {
                            origSegments.add(String.join(" ", ce.cleanParts));
                        }
                        String cmdString = String.join(" | ", origSegments);
                        backgroundJobs.add(new BackgroundJob(jobId, pid, cmdString, lastProcess));
                    } else {
                        for (Process process : processes) {
                            process.waitFor();
                        }
                    }
                } catch (Exception e) {
                    System.err.println(e.getMessage());
                }
            }
        }
    }

        scanner.close();
    }
}
