package org.career.navigator.integration;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.career.navigator.dto.TestQuestion;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class OllamaClient {

    private static final String SYSTEM_PROMPT = """
        Составляй технические тесты на русском языке. Возвращай только JSON:
        {"questions":[{"question":"...","options":["...","...","...","..."],"correctIndex":0,"difficulty":"easy"}]}
        Состав набора задаётся в запросе. correctIndex — индекс от 0 до 3.
        difficulty каждого вопроса: easy, medium или hard. Не добавляй баллы в JSON.
        Для смешанного теста создай ровно 6 вопросов: 2 easy, 2 medium, 2 hard.
        Сложности должны различаться по требуемому рассуждению, а не только по метке.

        Каждый вопрос содержит все условия и имеет ровно один правильный вариант.
        Проверь каждый из четырёх вариантов: правильный верен, остальные неверны.
        Если верны два варианта, переделай вопрос. Не используй «всё перечисленное».
        Варианты самостоятельны, без буквенных меток и ссылок друг на друга.
        Сохраняй точный синтаксис кода. Не угадывай недостающие объявления.
        Вопросы в наборе разные. Не копируй пример из истории диалога.
        Внутри строк JSON пиши только вопрос и варианты: без вступлений,
        рассуждений о задании, Markdown и постороннего текста.
        """;

    private final String baseUrl;
    private final String model;
    private final HttpClient httpClient;
    private final Gson gson;

    public OllamaClient(Gson gson) {
        this(System.getenv().getOrDefault("OLLAMA_URL", "http://localhost:11434"),
            System.getenv().getOrDefault("OLLAMA_MODEL", "qwen2.5-coder:7b"), gson);
    }

    public OllamaClient(String baseUrl, String model, Gson gson) {
        this.baseUrl = baseUrl.endsWith("/")
            ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.model = model;
        this.gson = gson;
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();
    }

    public List<TestQuestion> generateQuestions(String skillName, String difficulty, int count)
        throws IOException, InterruptedException {
        if (skillName == null || skillName.isBlank()) {
            throw new IllegalArgumentException("Skill name is required");
        }
        if (count < 1 || count > 15) {
            throw new IllegalArgumentException("Question count must be between 1 and 15");
        }

        String normalizedDifficulty = normalizeDifficulty(difficulty);
        if ("mixed".equals(normalizedDifficulty) && count != 6) {
            throw new IllegalArgumentException("A mixed test must contain exactly six questions");
        }

        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        body.addProperty("stream", false);
        if (model.toLowerCase(Locale.ROOT).startsWith("qwen3")) {
            body.addProperty("think", false);
        }
        body.add("format", buildQuestionsSchema(count, normalizedDifficulty));

        // Starting point for evaluation, not a guarantee of factual correctness.
        JsonObject options = new JsonObject();
        options.addProperty("temperature", 0.3);
        options.addProperty("num_ctx", 4096);
        options.addProperty("num_predict", 3072);
        body.add("options", options);

        JsonArray messages = new JsonArray();
        messages.add(message("system", SYSTEM_PROMPT));
        if ("java".equalsIgnoreCase(skillName.trim())) {
            messages.add(message("user", "Покажи один эталонный вопрос medium по Java 17: "
                + "анализ одного полного фрагмента кода, варианты — результаты его выполнения."));
            messages.add(message("assistant", javaExample()));
        }
        messages.add(message("user", buildUserPrompt(skillName, normalizedDifficulty, count)));
        body.add("messages", messages);

        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
            .uri(URI.create(baseUrl + "/api/chat"))
            .timeout(Duration.ofSeconds(300))
            .header("Content-Type", "application/json; charset=UTF-8")
            .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body)));

        String tunnelKey = System.getenv("OLLAMA_TUNNEL_KEY");
        if (tunnelKey != null && !tunnelKey.isBlank()) {
            requestBuilder.header("X-Token", tunnelKey.trim());
        }

        HttpRequest request = requestBuilder.build();

        HttpResponse<String> response =
            httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("Ollama returned HTTP " + response.statusCode()
                + ": " + response.body());
        }

        try {
            JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
            System.out.println("[Ollama] model=" + model
                + ", prompt_tokens=" + root.get("prompt_eval_count")
                + ", output_tokens=" + root.get("eval_count")
                + ", finish=" + root.get("done_reason"));
            if (root.has("error")) {
                throw new IOException("Ollama reported an error: " + root.get("error"));
            }
            if (root.has("done_reason")
                && "length".equals(root.get("done_reason").getAsString())) {
                throw new IOException("Ollama response was truncated; no test was created");
            }
            JsonObject reply = root.getAsJsonObject("message");
            String content = requiredString(reply, "content");
            if (root.has("done") && !root.get("done").getAsBoolean()) {
                throw new IOException("Ollama response is not complete");
            }
            return parseQuestions(content, count, normalizedDifficulty);
        } catch (RuntimeException e) {
            throw new IOException("Invalid response envelope from Ollama", e);
        }
    }

    public List<TestQuestion> generateMixedQuestions(String skillName)
        throws IOException, InterruptedException {
        return generateQuestions(skillName, "mixed", 6);
    }

    private static String normalizeDifficulty(String difficulty) {
        if (difficulty == null || difficulty.isBlank()) return "medium";
        return switch (difficulty.trim().toLowerCase(Locale.ROOT)) {
            case "mixed" -> "mixed";
            case "easy", "лёгкая", "легкая" -> "easy";
            case "medium", "средняя" -> "medium";
            case "hard", "сложная" -> "hard";
            default -> throw new IllegalArgumentException("Invalid difficulty");
        };
    }

    private static JsonObject message(String role, String content) {
        JsonObject message = new JsonObject();
        message.addProperty("role", role);
        message.addProperty("content", content);
        return message;
    }

    private String javaExample() {
        JsonObject question = new JsonObject();
        question.addProperty("question", "Что выведет программа на Java 17?\n"
            + "import java.util.*;\n"
            + "public class Example {\n"
            + "  public static void main(String[] args) {\n"
            + "    List<Integer> xs = new ArrayList<>(List.of(10, 20, 30));\n"
            + "    xs.remove(1);\n"
            + "    System.out.println(xs);\n"
            + "  }\n}");
        JsonArray options = new JsonArray();
        options.add("[10, 30]");
        options.add("[20, 30]");
        options.add("[10, 20, 30]");
        options.add("Ошибка компиляции");
        question.add("options", options);
        question.addProperty("correctIndex", 0);
        question.addProperty("difficulty", "medium");
        JsonArray questions = new JsonArray();
        questions.add(question);
        JsonObject root = new JsonObject();
        root.add("questions", questions);
        return gson.toJson(root);
    }

    private static String buildUserPrompt(String skillName, String difficulty, int count) {
        String normalized = normalizeDifficulty(difficulty);
        String requirements = switch (normalized) {
            case "mixed" -> """
                Это единый смешанный тест: ровно 2 easy, 2 medium и 2 hard.
                Сначала 2 лёгких, затем 2 средних, затем 2 сложных вопроса.
                easy: один базовый механизм и один короткий шаг рассуждения.
                medium: анализ кода или конкретной практической ситуации,
                а не узнавание термина. Нужны несколько связанных шагов.
                hard: взаимодействие двух механизмов и существенное граничное условие.
                Сложность определяется задачей, а не редкой терминологией.
                Во всех вопросах используй разные проверяемые ситуации.
                В поле difficulty явно укажи уровень соответствующего вопроса.
                """;
            case "easy", "лёгкая", "легкая" -> """
                Уровень easy: простая задача на один базовый механизм.
                """;
            case "hard", "сложная" -> """
                Уровень hard: задача на взаимодействие двух механизмов
                с конкретными условиями, без редких терминов ради сложности.
                """;
            default -> """
                Уровень medium: анализ поведения кода или практической ситуации,
                а не узнавание термина, ключевого слова или синтаксиса конструктора.
                """ + "Минимум " + ((count * 3 + 4) / 5)
                + " вопросов должны содержать код или конкретную практическую ситуацию.\n";
        };

        String prompt = "Навык: " + skillName.trim() + ".\n"
            + "Создай ровно " + count + " вопросов.\n" + requirements
            + "Пиши кратко; фрагмент кода — не более 12 строк.\n"
            + ("mixed".equals(normalized) ? ""
                : "У каждого вопроса difficulty=\"" + normalized + "\".\n");

        if ("java".equalsIgnoreCase(skillName.trim())) {
            var topics = new ArrayList<>(List.of(
                "изменение списка во время обхода", "equals и hashCode в HashSet",
                "выбор перегруженного метода", "переопределение методов",
                "try, catch и finally", "порядок закрытия AutoCloseable",
                "ограничения wildcard в generics", "ленивые операции Stream",
                "Optional.orElse и Optional.orElseGet", "изменяемый объект в final-поле",
                "equals и == для строк", "порядок инициализации полей",
                "default-методы интерфейса", "лямбда и захват переменной",
                "распаковка null", "целочисленные преобразования",
                "Arrays.asList и изменение списка", "общие ссылки на один объект"));
            Collections.shuffle(topics);
            prompt += "Используй Java 17 и стандартную библиотеку, без preview-функций.\n"
                + "Каждый вопрос: один полный короткий код с main и импортами.\n"
                + "Спроси точный вывод, исключение или причину ошибки компиляции.\n"
                + "Варианты — результаты или причины, а не четыре альтернативных программы.\n"
                + "Объяви все используемые классы, поля и методы. Код пиши без Markdown.\n"
                + "Условия должны исключать несколько правильных ответов.\n"
                + "План набора: по одному вопросу на каждую тему в указанном порядке.\n";
            if ("mixed".equals(normalized)) {
                var easy = new ArrayList<>(List.of("целочисленное деление",
                    "базовые операции со строками", "индексы массива", "распаковка null"));
                var medium = new ArrayList<>(List.of("Arrays.asList и изменение списка",
                    "ленивые операции Stream", "выбор перегруженного метода",
                    "Optional.orElse и Optional.orElseGet"));
                var hard = new ArrayList<>(List.of("изменяемый ключ и поиск в HashMap",
                    "try-with-resources и подавленные исключения",
                    "порядок инициализации и переопределённый метод",
                    "wildcard в generics и допустимые операции"));
                Collections.shuffle(easy);
                Collections.shuffle(medium);
                Collections.shuffle(hard);
                prompt += "1. easy: " + easy.get(0) + ".\n2. easy: " + easy.get(1)
                    + ".\n3. medium: " + medium.get(0) + ".\n4. medium: " + medium.get(1)
                    + ".\n5. hard: " + hard.get(0) + ".\n6. hard: " + hard.get(1) + ".\n";
            } else {
                for (int i = 0; i < count; i++) {
                    prompt += (i + 1) + ". " + topics.get(i) + ".\n";
                }
                prompt += "Сложность каждой темы адаптируй к заданному уровню.\n";
            }
        }
        return prompt;
    }

    private List<TestQuestion> parseQuestions(String content, int expectedCount, String difficulty)
        throws IOException {
        try {
            JsonObject parsed = JsonParser.parseString(content).getAsJsonObject();
            JsonArray array = parsed.getAsJsonArray("questions");
            if (array == null || array.size() != expectedCount) {
                throw new IOException("Ollama must return exactly " + expectedCount + " questions");
            }

            List<TestQuestion> result = new ArrayList<>();
            Set<String> seenQuestions = new HashSet<>();
            for (int i = 0; i < array.size(); i++) {
                JsonObject item = array.get(i).getAsJsonObject();
                String questionDifficulty = requiredString(item, "difficulty");
                if (!Set.of("easy", "medium", "hard").contains(questionDifficulty)
                    || (!"mixed".equals(difficulty) && !difficulty.equals(questionDifficulty))) {
                    throw new IOException("Unexpected question difficulty");
                }
                String text = requiredString(item, "question");
                validateDisplayText(text, "question", 2500);
                if (text.codePoints().noneMatch(cp ->
                    Character.UnicodeScript.of(cp) == Character.UnicodeScript.CYRILLIC)) {
                    throw new IOException("Question " + (i + 1) + " must be written in Russian");
                }
                if (!seenQuestions.add(normalizeWhitespace(text).toLowerCase(Locale.ROOT))) {
                    throw new IOException("Duplicate question at position " + (i + 1));
                }

                JsonArray values = item.getAsJsonArray("options");
                if (values == null || values.size() != 4) {
                    throw new IOException("Question " + (i + 1) + " must have exactly four options");
                }
                List<String> options = new ArrayList<>();
                Set<String> seenOptions = new HashSet<>();
                for (JsonElement value : values) {
                    String option = stringValue(value, "option");
                    validateDisplayText(option, "option", 1000);
                    // Preserve case and internal whitespace: both may matter in code.
                    if (!seenOptions.add(option)) {
                        throw new IOException("Duplicate option in question " + (i + 1));
                    }
                    options.add(option);
                }

                JsonElement index = item.get("correctIndex");
                if (index == null || !index.isJsonPrimitive()
                    || !index.getAsJsonPrimitive().isNumber()) {
                    throw new IOException("correctIndex must be an integer");
                }
                int correctIndex = index.getAsBigDecimal().intValueExact();
                if (correctIndex < 0 || correctIndex > 3) {
                    throw new IOException("correctIndex must be between 0 and 3");
                }

                // Shuffle positions while preserving the original answer key.
                List<Integer> order = new ArrayList<>(List.of(0, 1, 2, 3));
                Collections.shuffle(order);
                List<String> shuffled = new ArrayList<>();
                for (int originalIndex : order) {
                    shuffled.add(options.get(originalIndex));
                }
                result.add(new TestQuestion(text, List.copyOf(shuffled),
                    order.indexOf(correctIndex), questionDifficulty));
            }
            if ("mixed".equals(difficulty)) {
                for (String level : List.of("easy", "medium", "hard")) {
                    if (result.stream().filter(q -> level.equals(q.difficulty())).count() != 2) {
                        throw new IOException("A mixed test must contain exactly two questions per difficulty");
                    }
                }
            }
            return List.copyOf(result);
        } catch (RuntimeException e) {
            throw new IOException("Invalid question JSON from Ollama", e);
        }
    }

    private static String requiredString(JsonObject object, String key) throws IOException {
        if (object == null) {
            throw new IOException("Missing object containing " + key);
        }
        return stringValue(object.get(key), key);
    }

    private static String stringValue(JsonElement value, String field) throws IOException {
        if (value == null || !value.isJsonPrimitive()
            || !value.getAsJsonPrimitive().isString() || value.getAsString().isBlank()) {
            throw new IOException("Expected a non-empty string: " + field);
        }
        return value.getAsString().trim();
    }

    private static String normalizeWhitespace(String value) {
        return value.replaceAll("\\s+", " ").trim();
    }

    private static void validateDisplayText(String value, String field, int maxLength)
        throws IOException {
        if (value.length() > maxLength) {
            throw new IOException("Generated " + field + " is too long");
        }
        if (value.codePoints().anyMatch(cp -> {
            Character.UnicodeScript script = Character.UnicodeScript.of(cp);
            return script == Character.UnicodeScript.HAN
                || script == Character.UnicodeScript.HIRAGANA
                || script == Character.UnicodeScript.KATAKANA;
        })) {
            throw new IOException("Ollama returned unexpected CJK text in " + field);
        }
        String lower = value.toLowerCase(Locale.ROOT);
        for (String marker : List.of("```", "как языковая модель", "я предоставлю",
            "ниже представлены вопросы", "вот список вопросов", "as an ai")) {
            if (lower.contains(marker)) {
                throw new IOException("Ollama returned commentary or Markdown in " + field);
            }
        }
    }

    private static JsonObject buildQuestionsSchema(int count, String difficulty) {
        JsonObject stringType = new JsonObject();
        stringType.addProperty("type", "string");
        stringType.addProperty("minLength", 1);

        JsonObject optionsSchema = new JsonObject();
        optionsSchema.addProperty("type", "array");
        optionsSchema.add("items", stringType);
        optionsSchema.addProperty("minItems", 4);
        optionsSchema.addProperty("maxItems", 4);

        JsonObject indexType = new JsonObject();
        indexType.addProperty("type", "integer");
        indexType.addProperty("minimum", 0);
        indexType.addProperty("maximum", 3);

        JsonObject difficultyType = new JsonObject();
        difficultyType.addProperty("type", "string");
        JsonArray allowedDifficulties = new JsonArray();
        if ("mixed".equals(difficulty)) {
            for (String level : List.of("easy", "medium", "hard")) allowedDifficulties.add(level);
        } else {
            allowedDifficulties.add(difficulty);
        }
        difficultyType.add("enum", allowedDifficulties);

        JsonObject questionProps = new JsonObject();
        questionProps.add("question", stringType);
        questionProps.add("options", optionsSchema);
        questionProps.add("correctIndex", indexType);
        questionProps.add("difficulty", difficultyType);

        JsonArray questionRequired = new JsonArray();
        questionRequired.add("question");
        questionRequired.add("options");
        questionRequired.add("correctIndex");
        questionRequired.add("difficulty");

        JsonObject itemSchema = new JsonObject();
        itemSchema.addProperty("type", "object");
        itemSchema.add("properties", questionProps);
        itemSchema.add("required", questionRequired);
        itemSchema.addProperty("additionalProperties", false);

        JsonObject questionsSchema = new JsonObject();
        questionsSchema.addProperty("type", "array");
        questionsSchema.add("items", itemSchema);
        questionsSchema.addProperty("minItems", count);
        questionsSchema.addProperty("maxItems", count);

        JsonObject rootProps = new JsonObject();
        rootProps.add("questions", questionsSchema);
        JsonArray rootRequired = new JsonArray();
        rootRequired.add("questions");

        JsonObject rootSchema = new JsonObject();
        rootSchema.addProperty("type", "object");
        rootSchema.add("properties", rootProps);
        rootSchema.add("required", rootRequired);
        rootSchema.addProperty("additionalProperties", false);
        return rootSchema;
    }
}
