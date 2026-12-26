package view;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import javax.sound.sampled.*;

/** The voices that are already on the computer: no internet and no library. Texts never become part of a command. */
final class SystemSpeech {
    private static final int PATIENCE_SECONDS = 20;

    private SystemSpeech() {}

    /** The engine for this computer, or null where the game knows none. */
    static SpeechReader.Engine engine() {
        String system = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        return system.startsWith("windows") ? new Windows() : system.startsWith("mac") ? new Mac() : null;
    }

    /** The voices of Windows 10 and later, reached with the PowerShell that is part of Windows. */
    static final class Windows implements SpeechReader.Engine {
        // No double quotes in here: the script is one argument of the command line.
        private static final String VOICES = "$ErrorActionPreference='Stop';"
                + "Add-Type -AssemblyName System.Runtime.WindowsRuntime;"
                + "$null=[Windows.Media.SpeechSynthesis.SpeechSynthesizer,Windows.Media.SpeechSynthesis,ContentType=WindowsRuntime];"
                + "$voices=[Windows.Media.SpeechSynthesis.SpeechSynthesizer]::AllVoices;";
        private static final String LIST = VOICES + "$voices|ForEach-Object{$_.Language}";
        /** Reads the language and then one text in Base64 per line; writes one WAV file in Base64 per line. */
        private static final String SPEAK = VOICES
                + "$language=[Console]::In.ReadLine();"
                + "$s=New-Object Windows.Media.SpeechSynthesis.SpeechSynthesizer;"
                + "$s.Voice=$voices|Where-Object{$_.Language -like ($language+'*')}|Select-Object -First 1;"
                + "$asTask=([System.WindowsRuntimeSystemExtensions].GetMethods()|Where-Object{$_.Name -eq 'AsTask' -and "
                + "$_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'})[0]"
                + ".MakeGenericMethod([Windows.Media.SpeechSynthesis.SpeechSynthesisStream]);"
                + "while($null -ne ($line=[Console]::In.ReadLine())){"
                + "$text=[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($line));"
                + "$task=$asTask.Invoke($null,@($s.SynthesizeTextToStreamAsync($text)));"
                + "$sound=$task.GetAwaiter().GetResult();"
                + "$memory=New-Object IO.MemoryStream;"
                + "[IO.WindowsRuntimeStreamExtensions]::AsStreamForRead($sound).CopyTo($memory);"
                + "[Console]::Out.WriteLine([Convert]::ToBase64String($memory.ToArray()));[Console]::Out.Flush()}";

        @Override public Set<String> languages() throws IOException {
            var found = new HashSet<String>();
            for (String line : output(powerShell(LIST)).split("\\R"))
                if (line.length() >= 2) found.add(line.substring(0, 2).toLowerCase(Locale.ROOT));
            return found;
        }

        @Override public SpeechReader.Voice start(List<String> texts, String language) throws IOException {
            Process process = powerShell(SPEAK);
            var input = new StringBuilder(language).append('\n');
            for (String text : texts)
                input.append(Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8))).append('\n');
            try (var out = process.getOutputStream()) {
                out.write(input.toString().getBytes(StandardCharsets.US_ASCII));
            } catch (IOException failure) {
                process.destroyForcibly();
                throw failure;
            }
            var lines = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.US_ASCII));
            return new SpeechReader.Voice() {
                @Override public byte[] next() throws IOException {
                    String line = lines.readLine();
                    try {
                        return line == null ? null : Base64.getDecoder().decode(line.strip());
                    } catch (IllegalArgumentException notSound) {
                        throw new IOException("No sound from the voice", notSound);
                    }
                }
                @Override public void close() { process.destroyForcibly(); }
            };
        }

        private static Process powerShell(String script) throws IOException {
            String windows = System.getenv().getOrDefault("SystemRoot", "C:\\Windows");
            return new ProcessBuilder(windows + "\\System32\\WindowsPowerShell\\v1.0\\powershell.exe",
                    "-NoLogo", "-NoProfile", "-NonInteractive", "-Command", script)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        }
    }

    /** The voices of macOS, reached with its own command {@code say}. */
    static final class Mac implements SpeechReader.Engine {
        private static final String SAY = "/usr/bin/say";
        private static final Pattern VOICE = Pattern.compile("(.+?)\\s+([a-z]{2,3})[_-]\\w+\\s+#.*");
        /** Clear voices. The list of macOS also has joke voices, and those come first in the alphabet. */
        private static final List<String> CLEAR = List.of("Samantha", "Alex", "Daniel", "Karen", "Carmit");
        private Map<String, String> voices = Map.of();

        /** One voice for each language, from the answer of {@code say -v ?}. */
        static Map<String, String> voices(String list) {
            var found = new HashMap<String, String>();
            for (String line : list.split("\\R")) {
                var voice = VOICE.matcher(line);
                if (!voice.matches()) continue;
                String name = voice.group(1), language = voice.group(2);
                String before = found.get(language);
                if (before == null || rank(name) < rank(before)) found.put(language, name);
            }
            return found;
        }

        private static int rank(String name) {
            int at = CLEAR.indexOf(name);
            return at < 0 ? CLEAR.size() : at;
        }

        @Override public Set<String> languages() throws IOException {
            voices = voices(output(new ProcessBuilder(SAY, "-v", "?")
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start()));
            return voices.keySet();
        }

        @Override public SpeechReader.Voice start(List<String> texts, String language) {
            var left = new ArrayDeque<>(texts);
            String voice = voices.get(language);
            return new SpeechReader.Voice() {
                private Process process;
                private boolean closed;

                @Override public byte[] next() throws IOException {
                    if (left.isEmpty()) return null;
                    Path folder = Files.createTempDirectory("cheetah-voice");
                    Path text = folder.resolve("text.txt"), sound = folder.resolve("sound.wav");
                    try {
                        Files.writeString(text, left.remove());
                        Process say = start(text, sound);
                        if (!say.waitFor(PATIENCE_SECONDS, TimeUnit.SECONDS) || say.exitValue() != 0) {
                            say.destroyForcibly();
                            throw new IOException("No sound from the voice");
                        }
                        return Files.readAllBytes(sound);
                    } catch (InterruptedException stopped) {
                        Thread.currentThread().interrupt();
                        throw new IOException("The voice was interrupted", stopped);
                    } finally {
                        Files.deleteIfExists(text);
                        Files.deleteIfExists(sound);
                        Files.deleteIfExists(folder);
                    }
                }

                private synchronized Process start(Path text, Path sound) throws IOException {
                    if (closed) throw new IOException("The voice was closed");
                    return process = new ProcessBuilder(SAY, "-v", voice, "-f", text.toString(), "-o", sound.toString(),
                            "--data-format=LEI16@22050").redirectErrorStream(true)
                            .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
                }

                @Override public synchronized void close() {
                    closed = true;
                    if (process != null) process.destroyForcibly();
                }
            };
        }
    }

    /** Everything a short command writes. A command that hangs is ended. */
    private static String output(Process process) throws IOException {
        CompletableFuture.delayedExecutor(PATIENCE_SECONDS, TimeUnit.SECONDS).execute(process::destroyForcibly);
        process.getOutputStream().close();
        try (var in = process.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    static void play(byte[] wav, BooleanSupplier stopped) throws IOException {
        try (var sound = AudioSystem.getAudioInputStream(new ByteArrayInputStream(wav));
             var line = AudioSystem.getSourceDataLine(sound.getFormat())) {
            int second = (int) sound.getFormat().getFrameRate() * sound.getFormat().getFrameSize();
            line.open(sound.getFormat(), second / 5);                    // a short buffer, so that a stop is heard at once
            line.start();
            byte[] piece = new byte[sound.getFormat().getFrameSize() * 1024];
            for (int size; !stopped.getAsBoolean() && (size = sound.read(piece)) > 0; ) line.write(piece, 0, size);
            if (stopped.getAsBoolean()) line.flush();
            else line.drain();
        } catch (UnsupportedAudioFileException | LineUnavailableException | IllegalArgumentException noSound) {
            throw new IOException("The voice cannot be played", noSound);
        }
    }
}
