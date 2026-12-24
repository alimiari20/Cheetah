package model;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.LongBuffer;
import java.nio.file.*;
import java.util.*;

/**
 * Local multilingual MiniLM inference using the model's tokenizer and masked mean pooling.
 * The optional ONNX Runtime and tokenizer libraries are reached by reflection, so the project
 * compiles without them; when they are missing, the constructor throws and QuestionAnalysis
 * falls back to the exact-text duplicate check.
 */
final class QuestionEmbeddings {
    private final Object environment;   // ai.onnxruntime.OrtEnvironment
    private final Object session;       // ai.onnxruntime.OrtSession
    private final Object tokenizer;     // ai.djl.huggingface.tokenizers.HuggingFaceTokenizer
    private final Class<?> tensorClass; // ai.onnxruntime.OnnxTensor

    QuestionEmbeddings() throws Exception {
        Path assets = assets();
        Path model = assets.resolve("model.onnx");
        Path vocabulary = assets.resolve("tokenizer.json");
        if (!Files.isRegularFile(model) || !Files.isRegularFile(vocabulary)) {
            throw new IOException("Question model files are missing.");
        }
        Class<?> environmentClass = load("ai.onnxruntime.OrtEnvironment");
        Class<?> optionsClass = load("ai.onnxruntime.OrtSession$SessionOptions");
        tensorClass = load("ai.onnxruntime.OnnxTensor");
        environment = environmentClass.getMethod("getEnvironment").invoke(null);
        tokenizer = loadTokenizer(vocabulary);
        Object options = optionsClass.getConstructor().newInstance();
        try {
            optionsClass.getMethod("setIntraOpNumThreads", int.class).invoke(options, 2);
            session = environmentClass.getMethod("createSession", String.class, optionsClass)
                    .invoke(environment, model.toString(), options);
        } catch (Exception | LinkageError ex) {
            ((AutoCloseable) tokenizer).close();
            throw ex;
        } finally {
            ((AutoCloseable) options).close();
        }
    }

    private static Class<?> load(String name) throws IOException {
        try {
            return Class.forName(name, true, QuestionEmbeddings.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError missing) {
            throw new IOException("Optional question analysis library is missing: " + name, missing);
        }
    }

    private static synchronized Object loadTokenizer(Path vocabulary) throws Exception {
        Class<?> tokenizerClass = load("ai.djl.huggingface.tokenizers.HuggingFaceTokenizer");
        Class<?> utils = load("ai.djl.util.Utils");
        String os=System.getProperty("os.name").toLowerCase(Locale.ROOT);
        String arch=System.getProperty("os.arch");
        String platformArch=switch(arch) {
            case "amd64","x86_64" -> "x86_64";
            case "aarch64","arm64" -> "aarch64";
            default -> throw new IOException("Unsupported question tokenizer architecture: "+arch);
        };
        String platform=(os.startsWith("windows")?"win":os.startsWith("mac")?"osx":os)+"-"+platformArch;
        String library=System.mapLibraryName("tokenizers");
        List<String> files=os.startsWith("windows")
                ? List.of("libwinpthread-1.dll","libgcc_s_seh-1.dll","libstdc++-6.dll",library)
                : List.of(library);
        Path cache=((Path) utils.getMethod("getCacheDir").invoke(null))
                .resolve("cheetah-question-tokenizer-" + (platform.equals("osx-x86_64") ? "0.29.0" : "0.33.0"))
                .resolve(platform);
        Files.createDirectories(cache);
        // Resolve JNI directly from the tokenizer JAR when it is reached through the app manifest.
        for(String file:files) {
            Path destination=cache.resolve(file);
            if(Files.isRegularFile(destination)) continue;
            try(InputStream nativeFile=tokenizerClass.getResourceAsStream("/native/lib/"+platform+"/cpu/"+file)) {
                if(nativeFile==null) throw new IOException("Bundled question tokenizer is unavailable for "+platform);
                Path temporary=Files.createTempFile(cache,"tokenizer-",".tmp");
                try {
                    Files.copy(nativeFile,temporary,StandardCopyOption.REPLACE_EXISTING);
                    try { Files.move(temporary,destination); }
                    catch(FileAlreadyExistsException ignored) { /* Another process extracted this file. */ }
                } finally {
                    Files.deleteIfExists(temporary);
                }
            }
        }
        String key="RUST_LIBRARY_PATH";
        String previous=System.setProperty(key,cache.resolve(library).toAbsolutePath().toString());
        try {
            return tokenizerClass.getMethod("newInstance", Path.class, Map.class)
                    .invoke(null, vocabulary, Map.of("truncation","true","maxLength","128"));
        } finally {
            if(previous==null) System.clearProperty(key);
            else System.setProperty(key,previous);
        }
    }

    private static Path assets() throws Exception {
        String override = System.getProperty("cheetah.questionModel");
        if (override != null) return Path.of(override).toAbsolutePath();
        Path source = Path.of(QuestionEmbeddings.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        if (Files.isDirectory(source)) {
            Path adjacent=source.resolve("model");
            return Files.isRegularFile(adjacent.resolve("model.onnx")) ? adjacent : Path.of("target","question-ai-assets","model").toAbsolutePath();
        }
        return source.getParent().resolve("model");
    }

    float[] embed(String text) throws Exception {
        Object encoded = tokenizer.getClass().getMethod("encode", String.class).invoke(tokenizer, text);
        Class<?> encoding = encoded.getClass();
        long[] ids = (long[]) encoding.getMethod("getIds").invoke(encoded);
        long[] mask = (long[]) encoding.getMethod("getAttentionMask").invoke(encoded);
        long[] typeIds = (long[]) encoding.getMethod("getTypeIds").invoke(encoded);
        long[] shape = {1, ids.length};
        if (ids.length < 1 || ids.length > 128) throw new IllegalArgumentException("Invalid tokenizer length");
        try (AutoCloseable input = tensor(ids,shape); AutoCloseable attention = tensor(mask,shape);
             AutoCloseable types = tensor(typeIds,shape)) {
            Map<String,Object> inputs = new HashMap<>();
            inputs.put("input_ids",input);
            inputs.put("attention_mask",attention);
            @SuppressWarnings("unchecked")
            Set<String> names = (Set<String>) session.getClass().getMethod("getInputNames").invoke(session);
            if (names.contains("token_type_ids")) inputs.put("token_type_ids",types);
            Method run = session.getClass().getMethod("run", Map.class);
            try (AutoCloseable result = (AutoCloseable) run.invoke(session, inputs)) {
                Optional<?> output = (Optional<?>) result.getClass().getMethod("get", String.class).invoke(result, "last_hidden_state");
                Object value = output.orElseThrow();
                float[][] tokens = ((float[][][]) value.getClass().getMethod("getValue").invoke(value))[0];
                float[] pooled = new float[tokens[0].length];
                for(int i=0;i<tokens.length;i++) if(mask[i]!=0)
                    for(int j=0;j<pooled.length;j++) pooled[j]+=tokens[i][j];
                double sum=0;
                for(float v:pooled) sum+=v*v;
                double norm=Math.sqrt(sum);
                if (!(norm>0) || !Double.isFinite(norm)) throw new IllegalStateException("Invalid question embedding");
                for(int i=0;i<pooled.length;i++) pooled[i]/=norm;
                return pooled;
            }
        }
    }

    private AutoCloseable tensor(long[] data,long[] shape) throws Exception {
        Class<?> environmentClass = environment.getClass();
        Method create = tensorClass.getMethod("createTensor", environmentClass, LongBuffer.class, long[].class);
        return (AutoCloseable) create.invoke(null, environment, LongBuffer.wrap(data), shape);
    }
}
