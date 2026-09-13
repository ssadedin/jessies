package terminator.llm;

import java.util.*;
import java.util.regex.*;
import org.jessies.test.*;

/**
 * A model's reply, interpreted using the output convention in section 6.2 of the plan: a line of the form
 * "COMMAND: <command>" marks a command the user could run.
 *
 * The prompts ask for the COMMAND line first, but local models often explain first, or give several steps,
 * so the first COMMAND line anywhere in the reply is the suggested command (the one Tab inserts and Copy
 * copies). The reply is shown in its original order with the "COMMAND:" labels removed.
 *
 * @param command the suggested command, if the reply contains one
 * @param text the reply as it should be shown, without "COMMAND:" labels
 */
public record SuggestionReply(Optional<String> command, String text) {
    private static final Pattern COMMAND_LINE = Pattern.compile("(?i)^\\s*command:\\s*(.*?)\\s*$");
    private static final Pattern FENCED = Pattern.compile("^```[\\w-]*\\n(.*)\\n```$", Pattern.DOTALL);

    public static SuggestionReply parse(String reply) {
        String text = reply.replace("\r\n", "\n").strip();
        // Some models wrap the whole reply in a code fence despite being asked not to.
        Matcher fenced = FENCED.matcher(text);
        if (fenced.matches()) {
            text = fenced.group(1).strip();
        }
        Optional<String> command = Optional.empty();
        ArrayList<String> shownLines = new ArrayList<>();
        for (String line : text.split("\n", -1)) {
            Matcher matcher = COMMAND_LINE.matcher(line);
            String lineCommand = matcher.matches() ? stripInlineCode(matcher.group(1)) : "";
            if (lineCommand.isEmpty()) {
                shownLines.add(line);
                continue;
            }
            if (command.isEmpty()) {
                command = Optional.of(lineCommand);
            }
            shownLines.add(lineCommand);
        }
        return new SuggestionReply(command, String.join("\n", shownLines).strip());
    }

    /**
     * Returns what to show the user.
     */
    public String displayText() {
        return text;
    }

    /**
     * Returns what Copy should copy: just the command if there is one, since that's what the user will run.
     */
    public String copyText() {
        return command.orElse(text);
    }

    private static String stripInlineCode(String command) {
        if (command.length() >= 2 && command.startsWith("`") && command.endsWith("`") && command.indexOf('`', 1) == command.length() - 1) {
            return command.substring(1, command.length() - 1).strip();
        }
        return command;
    }

    @Test private static void testParse() {
        SuggestionReply reply = parse("COMMAND: for i in *; do printf \"%-30s | %s\\n\" \"$i\" \"$(wc -w < \"$i\")\"; done\n");
        Assert.equals(reply.command(), Optional.of("for i in *; do printf \"%-30s | %s\\n\" \"$i\" \"$(wc -w < \"$i\")\"; done"));
        Assert.equals(reply.copyText(), reply.command().get());
        Assert.equals(reply.displayText(), reply.command().get());

        Assert.equals(parse("  command:   `du -sh * | sort -h`  ").command(), Optional.of("du -sh * | sort -h"));
        Assert.equals(parse("```\nCOMMAND: ls -la\n```").command(), Optional.of("ls -la"));
        // Backticks inside a command are left alone.
        Assert.equals(parse("COMMAND: `a` && `b`").command(), Optional.of("`a` && `b`"));

        SuggestionReply withExplanation = parse("COMMAND: make -f build/Makefile\r\n\r\nThere's no Makefile here.");
        Assert.equals(withExplanation.command(), Optional.of("make -f build/Makefile"));
        Assert.equals(withExplanation.copyText(), "make -f build/Makefile");
        Assert.equals(withExplanation.displayText(), "make -f build/Makefile\n\nThere's no Makefile here.");
    }

    @Test private static void testCommandNotFirst() {
        // gemma4:e2b, command-error-python-module: explanation first.
        SuggestionReply last = parse("The script failed because the pandas module is missing from the active conda environment.\nYou need to install pandas into the qc environment.\nCOMMAND: conda install pandas");
        Assert.equals(last.command(), Optional.of("conda install pandas"));
        Assert.equals(last.displayText(), "The script failed because the pandas module is missing from the active conda environment.\nYou need to install pandas into the qc environment.\nconda install pandas");

        // qwen3.8, command-error-git-push: several steps. The first command is the one to insert.
        SuggestionReply steps = parse("Someone else pushed new commits to the remote `main`.\n\nCOMMAND: git pull --rebase\n\nThen push your commit on top:\n\nCOMMAND: git push\n");
        Assert.equals(steps.command(), Optional.of("git pull --rebase"));
        Assert.equals(steps.displayText(), "Someone else pushed new commits to the remote `main`.\n\ngit pull --rebase\n\nThen push your commit on top:\n\ngit push");
        Assert.equals(steps.copyText(), "git pull --rebase");
    }

    @Test private static void testPlainText() {
        SuggestionReply reply = parse("There's no Makefile here.\nTry:\nmake -f build/Makefile\n");
        Assert.equals(reply.command(), Optional.empty());
        Assert.equals(reply.copyText(), "There's no Makefile here.\nTry:\nmake -f build/Makefile");
        // "COMMAND:" has to start the line, and an empty one isn't a command.
        Assert.equals(parse("Prefix every line with COMMAND: when it's a command").command(), Optional.empty());
        Assert.equals(parse("COMMAND:").command(), Optional.empty());
    }
}
