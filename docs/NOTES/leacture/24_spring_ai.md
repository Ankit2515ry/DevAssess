# Spring AI

- **Video:** [starts at 51:00:41](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=183641s)
- **Lecturer's code:**
  - [navinreddy20/SpringAIwithModels](https://github.com/navinreddy20/SpringAIwithModels) — Spring Boot 3.4.3, Java 21, **Spring AI 1.0.0-M6**. Three controllers (OpenAI, Anthropic, Ollama) plus a React "compare the models" UI (`src/main/llm-comparison-ui`).
  - [navinreddy20/SpringAI-Ollama-master](https://github.com/navinreddy20/SpringAI-Ollama-master) — Spring AI 1.0.0-M4, Ollama only, one `ChatClient.Builder` controller. Used again in the next part (DeepSeek).
- **Tested here with:** JDK 25 and **Ollama 0.40.23** on this machine (CPU only), with two small models I pulled: `qwen3:0.6b` (chat, a "thinking" model like DeepSeek-R1, 522 MB) and `nomic-embed-text` (embeddings, 274 MB).
  1. The lecturer's project ran **unchanged** (with dummy OpenAI/Anthropic keys, and the small model instead of `deepseek-r1:14b`, which is about 9 GB).
  2. A full demo on the latest **Spring AI 2.1.1 + Spring Boot 4.2.1** covered chat, metadata, thinking, temperature, prompt templates, structured output, streaming, memory, embeddings, vector search, RAG and tool calling.

  All outputs below are real. OpenAI/Anthropic were only called with a **dummy** key, to capture their error responses. No real keys were used.

---

## 1. AI, LLMs and the words you need

| Term | Meaning |
|---|---|
| **AI** | Machines doing tasks that need "intelligence" |
| **Machine learning** | Learning patterns from data instead of hand-written rules |
| **Generative AI** | Models that *generate* new text, images, code, audio |
| **LLM** (Large Language Model) | A huge neural network (transformer) trained on text to **predict the next token**. GPT (OpenAI), Claude (Anthropic), Gemini (Google), Llama (Meta), DeepSeek, Qwen, Gemma, Mistral |
| **Token** | A piece of text the model reads/writes (~¾ of an English word). Billing and limits are in tokens |
| **Prompt** | The input: instructions + question + context |
| **System prompt** | Instructions on *how* to behave ("You are a helpful Java tutor; answer briefly") |
| **Context window** | Max tokens (prompt + answer) the model can handle at once. `qwen3:0.6b` loaded here with 4096 |
| **Temperature** | Randomness: 0 = most likely tokens (focused, repeatable), higher = more creative/varied |
| **Hallucination** | A confident but **wrong** answer — the model predicts plausible text; it doesn't look facts up |
| **Embedding** | A list of numbers (a vector) representing the *meaning* of a text; similar meaning → nearby vectors |
| **RAG** | Retrieval-Augmented Generation: find relevant documents, put them in the prompt, then ask |
| **Tool / function calling** | The model asks *your code* to run a function (get today's date, query a DB) and uses the result |
| **Thinking / reasoning model** | Writes out reasoning steps before the answer (DeepSeek-R1, Qwen3, OpenAI o-series, Claude extended thinking) |

Two ways to use an LLM:

| | Cloud API (OpenAI, Anthropic, Google, …) | Local model (**Ollama**) |
|---|---|---|
| Quality | Best models | Smaller open models (good to very good with enough RAM/GPU) |
| Cost | Pay per token (needs an API key with credit) | Free (your hardware) |
| Privacy | Data sent to the provider | Stays on your machine |
| Speed | Fast | Depends on CPU/GPU |

C++ comparison: an LLM call is like calling a black-box function `string complete(string prompt)` — but non-deterministic, slow (seconds), it costs money per call, and it can return plausible nonsense. Your code must treat its output as untrusted input.

---

## 2. What Spring AI is

**Spring AI** (https://spring.io/projects/spring-ai) is the Spring project for building AI applications in Java. The idea is the same as Spring Data or JDBC: **one portable API, many providers**. You write against `ChatModel` / `ChatClient` / `EmbeddingModel` / `VectorStore`; switching from OpenAI to Ollama is mostly a dependency + property change.

It covers:
- Chat models: OpenAI, Anthropic, Ollama, Google (Gemini/Vertex AI), Azure OpenAI, Amazon Bedrock, Mistral, DeepSeek, …
- Embedding models, image, audio (speech-to-text, text-to-speech) and moderation models.
- Prompt templates, structured output (JSON → Java objects), streaming.
- Chat memory, **advisors** (interceptors around calls), RAG, vector stores (PGVector, Redis, MongoDB Atlas, Elasticsearch, Chroma, Pinecone, Qdrant, Neo4j, Milvus, a `SimpleVectorStore` in memory, …).
- Tool calling, **MCP** (Model Context Protocol) clients/servers, observability (Micrometer metrics and traces), evaluation.

Release history (dates from Maven Central):

| Version | Date | Notes |
|---|---|---|
| 0.8.x / 1.0.0-M1…M8 | 2024 – early 2025 | **milestones** (APIs changed between them) |
| **1.0.0-M6** | Feb 2025 | the lecturer's version |
| **1.0.0 GA** | 19 May 2025 | first stable release, Spring Boot 3.4/3.5; **starters renamed** |
| 1.1.0 | Nov 2025 | Boot 3.5 |
| **2.0.0** | Jun 2026 | built on **Spring Boot 4** / Spring Framework 7 |
| **2.1.1** | 17 Dec 2026 | latest; Spring Boot **4.2.1** |

### Artifact names changed (important when following the video)

| Milestones (lecturer, ≤ 1.0.0-M6) | 1.0 GA and later |
|---|---|
| `spring-ai-openai-spring-boot-starter` | **`spring-ai-starter-model-openai`** |
| `spring-ai-anthropic-spring-boot-starter` | `spring-ai-starter-model-anthropic` |
| `spring-ai-ollama-spring-boot-starter` | `spring-ai-starter-model-ollama` |
| `spring-ai-pgvector-store-spring-boot-starter` | `spring-ai-starter-vector-store-pgvector` |
| (vector store advisor in core) | 1.0: `spring-ai-advisors-vector-store` → **2.x: `spring-ai-vector-store-advisor`** (found when building the demo: the old name has no version in the 2.1.1 BOM) |

Properties changed too. In 2.1.1 the lecturer's `spring.ai.ollama.chat.options.model` is **deprecated**, and the configuration metadata says the replacement is **`spring.ai.ollama.chat.model`** (same for `spring.ai.ollama.embedding.options.model` → `spring.ai.ollama.embedding.model`).

Always import the **BOM**, so all Spring AI jars have matching versions:

```xml
<properties>
    <spring-ai.version>2.1.1</spring-ai.version>
</properties>
<dependencyManagement>
    <dependencies>
        <dependency>
            <groupId>org.springframework.ai</groupId>
            <artifactId>spring-ai-bom</artifactId>
            <version>${spring-ai.version}</version>
            <type>pom</type>
            <scope>import</scope>
        </dependency>
    </dependencies>
</dependencyManagement>
```

On https://start.spring.io the providers are in the **AI** section (OpenAI, Anthropic Claude, Ollama, PGVector, …).

---

## 3. API keys (OpenAI, Anthropic)

- **OpenAI:** https://platform.openai.com → API keys. The API is **paid separately** from ChatGPT Plus: add prepaid credit under Billing.
- **Anthropic:** https://console.anthropic.com → API keys, with credit under Plans & Billing.
- **Google Gemini:** Google AI Studio (has a free tier).

Give the key to Spring AI through a property, **without** putting it in Git:

```properties
spring.ai.openai.api-key=${OPENAI_API_KEY}
spring.ai.anthropic.api-key=${ANTHROPIC_API_KEY}
```

```bash
export OPENAI_API_KEY=sk-...            # Linux/macOS
```
```bat
set OPENAI_API_KEY=sk-...
```
```powershell
$env:OPENAI_API_KEY = "sk-..."
```

(Or the environment variable `SPRING_AI_OPENAI_API_KEY` directly — relaxed binding.) The lecturer's `application.properties` has the key lines commented out and empty, which is right. A leaked key is used by others **on your bill**: revoke it immediately in the provider's console.

---

## 4. Ollama: run models locally

**Ollama** (https://ollama.com) downloads and runs open models on your computer and exposes a REST API on **port 11434**.

Install: the Windows/macOS installer, or on Linux `curl -fsSL https://ollama.com/install.sh | sh`. It runs as a background service.

```bash
ollama --version                 # ollama version is 0.40.23
ollama pull qwen3:0.6b           # download a model (also: deepseek-r1:7b, llama3.2:3b, gemma3:4b, ...)
ollama pull nomic-embed-text     # an embedding model
ollama list                      # downloaded models
ollama run qwen3:0.6b            # chat in the terminal (/bye to quit)
ollama ps                        # models loaded in memory
ollama rm qwen3:0.6b             # delete a model
```

Real `ollama list` after pulling:

```
NAME                       ID              SIZE      MODIFIED
nomic-embed-text:latest    0a109f422b47    274 MB    Less than a second ago
qwen3:0.6b                 7df6b6e09427    522 MB    34 seconds ago
```

Real `GET /api/ps` (loaded model): `"parameter_size":"751.63M"`, `"quantization_level":"Q4_K_M"`, `"context_length":4096`, `"format":"gguf"`. **Quantization** (Q4 = about 4 bits per weight) is why a model with 0.75 billion parameters fits in about 0.5 GB.

Ollama's own REST API — what Spring AI calls under the hood (real):

```bash
curl -X POST localhost:11434/api/chat -d '{"model":"qwen3:0.6b","messages":[{"role":"user","content":"What is Java? One sentence."}],"stream":false}'
```

```
thinking: 'Okay, the user is asking what Java is in one sentence. Let me start by recalling the basic definition. Java is a programming language developed by Sun...'
content : 'Java is a statically typed, object-oriented programming language developed by Sun Microsystems.'
17 in 141 out tokens        (22.4 s on this CPU)
```

Current Ollama returns a thinking model's reasoning in a separate **`thinking`** field, not inside the answer. (Older Ollama versions put it inside `<think>…</think>` tags in the text — that's what you may see in the video.)

Model size vs hardware (rough guide): 1–3B parameters → runs on any laptop CPU; 7–8B → about 8 GB RAM; 14B (the lecturer's `deepseek-r1:14b`, about 9 GB) → 16 GB+ RAM or a GPU; 32B (`deepseek-r1:32b` in the second repo) → a strong GPU. Without a GPU, expect a few tokens per second.

---

## 5. The lecturer's project: one app, three LLMs

`pom.xml` (key parts):

```xml
<parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>3.4.3</version>
</parent>
<properties>
    <java.version>21</java.version>
    <spring-ai.version>1.0.0-M6</spring-ai.version>
</properties>
<dependencies>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-web</artifactId></dependency>
    <dependency><groupId>org.springframework.ai</groupId><artifactId>spring-ai-anthropic-spring-boot-starter</artifactId></dependency>
    <dependency><groupId>org.springframework.ai</groupId><artifactId>spring-ai-ollama-spring-boot-starter</artifactId></dependency>
    <dependency><groupId>org.springframework.ai</groupId><artifactId>spring-ai-openai-spring-boot-starter</artifactId></dependency>
</dependencies>
<!-- + spring-ai-bom ${spring-ai.version} in dependencyManagement -->
```

`application.properties`:

```properties
spring.application.name=SpringAIDemo
#spring.ai.openai.api-key=
#spring.ai.anthropic.api-key=
spring.ai.ollama.chat.options.model=deepseek-r1:14b
```

Each starter **auto-configures a model bean**: `OpenAiChatModel`, `AnthropicChatModel`, `OllamaChatModel`. Default models are chosen by the starter (overridable with `spring.ai.openai.chat.options.model=gpt-4o`, etc.).

### The lecturer's path: from `ChatModel` to `ChatClient`

**Step 1 — call the model directly** (`OpenAIController`):

```java
@RestController
@RequestMapping("/api/openai")
@CrossOrigin("*")
public class OpenAIController {

    private OpenAiChatModel chatModel;

    public OpenAIController(OpenAiChatModel chatModel) {
        this.chatModel = chatModel;
    }

    @GetMapping("/{message}")
    public ResponseEntity<String> getAnswer(@PathVariable String message) {
        String response = chatModel.call(message);       // String in, String out
        return ResponseEntity.ok(response);
    }
}
```

**Step 2 — the fluent `ChatClient`** (`AnthropicController`):

```java
private ChatClient chatClient;

public AnthropicController(AnthropicChatModel chatModel) {
    this.chatClient = ChatClient.create(chatModel);      // wrap a specific model
}

@GetMapping("/{message}")
public ResponseEntity<String> getAnswer(@PathVariable String message) {
    String response = chatClient
            .prompt(message)
            .call()
            .content();
    return ResponseEntity.ok(response);
}
```

**Step 3 — the full `ChatResponse` with metadata** (`OllamaController`):

```java
public OllamaController(OllamaChatModel chatModel) {
    this.chatClient = ChatClient.create(chatModel);
}

@GetMapping("/{message}")
public ResponseEntity<String> getAnswer(@PathVariable String message) {
    ChatResponse chatResponse = chatClient
            .prompt(message)
            .call()
            .chatResponse();

    System.out.println(chatResponse.getMetadata().getModel());     // which model answered

    String response = chatResponse.getResult().getOutput().getText();
    return ResponseEntity.ok(response);
}
```

**The single-model style** (`SpringAI-Ollama-master`'s `HelloController`) injects the auto-configured builder:

```java
public HelloController(ChatClient.Builder chatClient) {
    this.chatClient = chatClient.build();
}
```

**Why the lecturer uses `ChatClient.create(model)` in the three-model app** — real test: I added a controller injecting `ChatClient.Builder` to that project, and startup failed:

```
Parameter 1 of method chatClientBuilder in org.springframework.ai.autoconfigure.chat.client.ChatClientAutoConfiguration
required a single bean, but 3 were found:
	- anthropicChatModel ...
	- ollamaChatModel ...
	- openAiChatModel ...
```

With several models, Spring can't know which one the auto-configured builder should use. Create each `ChatClient` from a specific model (as the lecturer does), mark one model `@Primary`, or disable the auto builder with `spring.ai.chat.client.enabled=false`.

### Real runs of the lecturer's app

**No keys at all** → the app doesn't start:

```
Caused by: java.lang.IllegalArgumentException: OpenAI API key must be set. Use the connection property:
spring.ai.openai.api-key or spring.ai.openai.chat.api-key property.
```

Every included starter must be configurable, even if you only want Ollama.

**With dummy keys** (`SPRING_AI_OPENAI_API_KEY=dummy`, `SPRING_AI_ANTHROPIC_API_KEY=dummy`) it started in 5.6 s. Then:

| Request | Result (real) |
|---|---|
| `/api/ollama/hi` with `deepseek-r1:14b` (not pulled) | 500; log: `java.lang.RuntimeException: [404] Not Found - {"error":"model 'deepseek-r1:14b' not found"}` → run `ollama pull deepseek-r1:14b` |
| `/api/openai/hi` | 500; log: `NonTransientAiException: 401 - { "error": { "message": "Incorrect API key provided: dummy. ...", "code": "invalid_api_key" } }` |
| `/api/anthropic/hi` | 500; log: `NonTransientAiException: 401 - {"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}, ...}` |

**With `--spring.ai.ollama.chat.options.model=qwen3:0.6b`:**

```
GET /api/ollama/What%20is%20Java%3F%20Answer%20in%20one%20sentence.   (6.1 s)
-> Java is a high-level programming language created by Sun Microsystems in 1995, known for its object-oriented
   design and use in applications like web services, mobile apps, and desktop software.
console: qwen3:0.6b            <- the System.out.println of the model name
```

### The prompt is in the URL path — edge cases (real)

| Prompt | Result |
|---|---|
| `What%20is%20Java%3F` (`?` encoded, as the React UI does with `encodeURIComponent`) | works |
| `what%20is%201%2F2` (an encoded `/`) | **400** — Tomcat rejects encoded slashes in paths |
| `Reply...OK?ignored` (a raw `?`) | everything after `?` is treated as the query string and **silently dropped** |

Long prompts also hit URL length limits. Better: `@RequestParam` (`/chat?q=...`) or a POST body (`@RequestBody`), as in section 7.

### The React comparison UI

`src/main/llm-comparison-ui` (Vite + React): one text area → **"Compare All Models"** → sends the same prompt to `/api/openai/…`, `/api/anthropic/…` and `/api/ollama/…` in parallel, and shows each answer in its own card, in the order they arrive. The cards are labelled "OpenAI (GPT-4o)", "Anthropic (Claude)", "Ollama (Gemma 2)". The Ollama label doesn't match the configured `deepseek-r1:14b` — the label is just text. Run with `npm install` and `npm run dev` (Vite dev server, http://localhost:5173). `@CrossOrigin("*")` on the controllers allows it to call port 8080.

---

## 6. Core API: `ChatModel`, `Prompt`, messages, `ChatResponse`

```
ChatClient (fluent, advisors, tools, memory)  ──uses──►  ChatModel (one per provider: OpenAiChatModel, OllamaChatModel, ...)
                                                              │
                         Prompt = List<Message> + ChatOptions ┘
Message types: SystemMessage, UserMessage, AssistantMessage, ToolResponseMessage
ChatResponse ─► getResult(): Generation ─► getOutput(): AssistantMessage ─► getText()
             └► getMetadata(): model, usage (prompt/completion tokens), id, rate limits
```

- `ChatModel.call(String)` — simplest; `ChatModel.call(Prompt)` → `ChatResponse`.
- `ChatClient` — the recommended API (like `RestClient`/`WebClient`): `prompt()` → `.system(...)` `.user(...)` `.options(...)` `.advisors(...)` `.tools(...)` → `.call()` or `.stream()` → `.content()` / `.chatResponse()` / `.entity(...)`.

Real metadata (Spring AI 2.1.1):

```java
ChatResponse r = chatClient.prompt().user(q).call().chatResponse();
r.getMetadata().getModel();                       // "qwen3:0.6b"
r.getMetadata().getUsage().getPromptTokens();     // 43
r.getMetadata().getUsage().getCompletionTokens(); // 4
r.getResult().getMetadata().getFinishReason();    // "stop"
r.getResult().getOutput().getText();              // "Sun Microsystems."
```

```
GET /ai/meta?q=Name the creator of Java. Only the name.
-> {"model":"qwen3:0.6b","promptTokens":43,"completionTokens":4,"finishReason":"stop","text":"Sun Microsystems."}
```

The answer is **wrong** (James Gosling created Java at Sun Microsystems) — a tiny model hallucinating. Bigger models do far better, but you must never assume an LLM is right. The 43 prompt tokens include the default system prompt. On paid APIs, **usage = cost**: log it.

---

## 7. The improved demo: Spring AI 2.1.1 on Spring Boot 4.2.1

`pom.xml`:

```xml
<parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>4.2.1</version>
</parent>
<properties>
    <java.version>21</java.version>
    <spring-ai.version>2.1.1</spring-ai.version>
</properties>
<dependencies>
    <dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-webmvc</artifactId></dependency>
    <dependency><groupId>org.springframework.ai</groupId><artifactId>spring-ai-starter-model-ollama</artifactId></dependency>
    <dependency><groupId>org.springframework.ai</groupId><artifactId>spring-ai-vector-store-advisor</artifactId></dependency>
</dependencies>
<!-- + spring-ai-bom ${spring-ai.version} -->
```

`application.properties`:

```properties
spring.ai.ollama.base-url=http://localhost:11434
spring.ai.ollama.chat.model=qwen3:0.6b
spring.ai.ollama.embedding.model=nomic-embed-text
server.port=8094
```

`spring.ai.ollama.init.pull-model-strategy` (default `never`) can be set to `when_missing` to let Spring pull a missing model at startup.

The client, with defaults for every request:

```java
public AiController(ChatClient.Builder builder, ChatMemory chatMemory,
                    EmbeddingModel embeddingModel, VectorStore vectorStore) {
    this.chatClient = builder
            .defaultSystem("You are a helpful assistant for Java learners. Answer briefly.")
            .defaultOptions(OllamaChatOptions.builder().disableThinking())   // faster answers from a thinking model
            .build();
    ...
}

@GetMapping("/chat")
public String chat(@RequestParam String q) {
    return chatClient.prompt().user(q).call().content();
}
```

Real: `GET /ai/chat?q=What is Spring AI? One sentence.` → "Spring AI is a framework that combines Spring framework with AI technologies like machine learning and natural language processing to build intelligent applications." (35 s — the first call after startup loads the chat model again).

API detail in 2.x: `.options(...)` and `.defaultOptions(...)` take an options **builder** (`ChatOptions.builder()...`, `OllamaChatOptions.builder()...`), not a built object (checked with `javap`).

---

## 8. Options: temperature and friends

```java
@GetMapping("/temp")
public String temperature(@RequestParam String q, @RequestParam double t) {
    return chatClient.prompt().user(q)
            .options(ChatOptions.builder().temperature(t))     // portable options
            .call().content();
}
```

Portable options: `model`, `temperature`, `maxTokens`, `topP`, `topK`, `stopSequences`, `frequencyPenalty`, `presencePenalty`. Provider-specific ones are in `OpenAiChatOptions`, `AnthropicChatOptions`, `OllamaChatOptions` (`numCtx`, `numPredict`, `enableThinking()` …). Set them in properties (`spring.ai.ollama.chat.temperature=0.2`), as client defaults, or per request (per request wins).

Real results for "Suggest a name for a Java learning app. Only the name.":

| Setting | Answers |
|---|---|
| temperature 0 | "Java Learn", "JavaCode" (first two calls), then "Java Learn" ×3 |
| temperature 1.5 | "JavaEdu", "Javacademy" |
| default | "Java Learning App Name: JavaGyan", "Java Learning App Name: JavaLearner" |
| temperature 0, straight to Ollama's API (no Spring) | "Java Learning App Name: JavaGuru" ×3 |

Temperature 0 is *nearly* deterministic but not guaranteed (one call differed), and changing anything in the request (system prompt, options) changes the answer. Use low temperature for facts/extraction/code, higher for brainstorming.

---

## 9. Prompt templates and system prompts

```java
@GetMapping("/recommend")
public Map<String, String> recommend(@RequestParam String type, @RequestParam String year, @RequestParam String lang) {
    PromptTemplate template = new PromptTemplate(
            "Recommend one {type} released around {year} in {lang}. Reply with only the title and one line why.");
    Prompt prompt = template.create(Map.of("type", type, "year", year, "lang", lang));
    return Map.of("prompt", prompt.getContents(),
                  "answer", chatClient.prompt(prompt).call().content());
}
```

Real (`type=movie&year=2010&lang=English`):

```json
{"prompt":"Recommend one movie released around 2010 in English. Reply with only the title and one line why.",
 "answer":"The movie \"The Batman\" (2008) is released around 2010 in English. It's a critically acclaimed film ..."}
```

`{placeholders}` are filled by the template engine (StringTemplate). Templates can live in files: `@Value("classpath:/prompts/recommend.st") Resource template`. Inline form: `.user(u -> u.text("List 3 movies directed by {director}.").param("director", director))`.

(And again a hallucination: there's no 2008 film called "The Batman".)

**System prompt** = persistent instructions (role, tone, rules, format). Set per request (`.system("...")`) or as a default (`defaultSystem`). Users can try to override it ("ignore previous instructions…") — **prompt injection** — so never rely on the system prompt alone for security.

---

## 10. Structured output: JSON straight into Java objects

```java
public record Movie(String title, int year, String director) { }

@GetMapping("/movies")
public List<Movie> movies(@RequestParam String director) {
    return chatClient.prompt()
            .user(u -> u.text("List 3 movies directed by {director}.").param("director", director))
            .call()
            .entity(new ParameterizedTypeReference<List<Movie>>() { });
}
```

Spring AI appends format instructions with a **JSON schema** generated from the record to the prompt, then parses the reply with Jackson (`BeanOutputConverter`). `.entity(Movie.class)` for one object; `ListOutputConverter`, `MapOutputConverter` for lists of strings or maps.

Real (`director=Christopher Nolan`, 4 s):

```json
[{"title":"The Dark Knight","year":2008,"director":"Christopher Nolan"},
 {"title":"Inception","year":2010,"director":"Christopher Nolan"},
 {"title":"The Dark Knight Rises","year":2016,"director":"Christopher Nolan"}]
```

The structure is perfect; the data has an error (The Dark Knight Rises is from **2012**). Validate the objects you get back.

---

## 11. Streaming responses

Show the answer as it's generated (as ChatGPT does), instead of waiting for all of it:

```java
@GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
public Flux<String> stream(@RequestParam String q) {
    return chatClient.prompt().user(q).stream().content();
}
```

Real (`curl -N`), each token arrives as a Server-Sent Event:

```
data: 1

data: ,

data:  

data: 2
...
```

`Flux` is from Project Reactor (pulled in by Spring AI). Spring MVC can return it directly. In the browser, read it with `EventSource` or `fetch` + a stream reader.

---

## 12. Chat memory: conversations

LLMs are **stateless** — every call is independent. To "remember", the previous messages must be sent again each time. Spring AI does this with a `ChatMemory` + an advisor:

```java
@Bean
ChatMemory chatMemory() {
    return MessageWindowChatMemory.builder().maxMessages(10).build();   // keep the last 10 messages
}

@GetMapping("/memory")
public String memory(@RequestParam String q, @RequestParam(defaultValue = "default") String id) {
    return chatClient.prompt().user(q)
            .advisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
            .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, id))     // one memory per user/conversation
            .call().content();
}
```

Real:

```
id=navin  "My name is Navin and I teach Java."  -> I'm Navin, a Java teacher. How can I help you with your lessons?
id=navin  "What is my name?"                    -> My name is Navin. Let me know if you need help with Java lessons!
id=kiran  "What is my name?"                    -> My name is an assistant, and I'm here to help! ...
/chat (no memory) "What is my name?"            -> Hello! I am a helpful assistant. What can I do for you?
```

Memory is kept **per conversation id**, so different users don't see each other's history. (The tiny model mixes up "my" and "your" — it echoes the name back as its own.) The default repository is in memory (lost on restart); `spring-ai-starter-model-chat-memory-repository-jdbc` (also Cassandra, MongoDB, Neo4j, Redis) persists it. More history = more tokens = more cost — that's why there's a window.

---

## 13. Embeddings and vector stores

An **embedding model** turns text into a vector; texts with similar meaning get vectors pointing in similar directions. Similarity is usually measured with **cosine similarity** (1 = same direction).

```java
@GetMapping("/embed")
public Map<String, Object> embed(@RequestParam String a, @RequestParam String b) {
    float[] x = embeddingModel.embed(a);
    float[] y = embeddingModel.embed(b);
    double dot = 0, nx = 0, ny = 0;
    for (int i = 0; i < x.length; i++) { dot += x[i] * y[i]; nx += x[i] * x[i]; ny += y[i] * y[i]; }
    return Map.of("dimensions", x.length, "first3", List.of(x[0], x[1], x[2]),
                  "cosineSimilarity", Math.round(dot / Math.sqrt(nx * ny) * 1000) / 1000.0);
}
```

Real (`nomic-embed-text`):

| a | b | cosine similarity |
|---|---|---|
| dog | puppy | **0.79** |
| dog | database | 0.415 |
| How do I deploy Spring Boot? | Steps to put a Spring app on AWS | **0.715** (no shared keywords except "Spring", same meaning) |

Each vector has **768 dimensions** (`"first3":[0.0028281116,-0.011408126,-0.1614605]`). That's why semantic search beats keyword search.

A **vector store** saves documents with their embeddings and finds the closest ones to a query:

```java
@Bean
VectorStore vectorStore(EmbeddingModel embeddingModel) {
    SimpleVectorStore store = SimpleVectorStore.builder(embeddingModel).build();   // in memory, for demos
    store.add(List.of(
            new Document("Telusko Job Portal: employers can post at most 3 free job posts per month."),
            new Document("Telusko Job Portal: a job post stays visible for 45 days, then it is archived."),
            new Document("Telusko Job Portal: support is available on weekdays from 10 AM to 6 PM IST at help@telusko-jobs.example."),
            new Document("Spring Boot uses embedded Tomcat on port 8080 by default.")));
    return store;
}

vectorStore.similaritySearch(SearchRequest.builder().query(q).topK(2).build());
```

Real search for "How long is a job post shown?":

```
0.800  Telusko Job Portal: a job post stays visible for 45 days, then it is archived.
0.722  Telusko Job Portal: employers can post at most 3 free job posts per month.
```

Note the app took **91 s to start**: `store.add(...)` calls the embedding model for each document during startup (and loads the model the first time). Real apps embed documents once (an ingestion job) into a persistent store such as **PGVector** (PostgreSQL extension, `spring-ai-starter-vector-store-pgvector`), Redis, MongoDB Atlas, Elasticsearch, Qdrant or Pinecone. To load files, use document readers (PDF, Tika, JSON, Markdown) and a `TokenTextSplitter` to cut them into chunks.

---

## 14. RAG: answering from your own data

The model doesn't know your company's rules, your database or anything after its training cutoff. **RAG**:

```
question ──embed──► vector store: find top-k similar chunks ──► prompt = question + those chunks ("context") ──► LLM ──► answer
```

```java
@GetMapping("/rag")
public Map<String, String> rag(@RequestParam String q) {
    String without = chatClient.prompt().user(q).call().content();
    String with = chatClient.prompt().user(q)
            .advisors(QuestionAnswerAdvisor.builder(vectorStore).build())   // retrieval + context injection
            .call().content();
    return Map.of("withoutRag", without, "withRag", with);
}
```

Real:

| Question | Without RAG | With RAG |
|---|---|---|
| How many days does a job post stay visible on the Telusko Job Portal? | "typically stays visible … for **12 months**" (invented) | "The job post stays visible for **45 days**" ✔ |
| What is the support email of the Telusko Job Portal? | "**support@telusko.com**" (invented) | "**help@telusko-jobs.example**" ✔ |

RAG is the standard way to make LLM answers grounded in your documents (FAQ bots, docs search, "chat with your PDFs"). `RetrievalAugmentationAdvisor` (module `spring-ai-rag`) is the more configurable version: query rewriting, multiple retrievers, and so on.

---

## 15. Tool calling: let the model use your Java methods

LLMs can't know today's date or query your database. With **tools**, the model replies "please call `openPositions("java")`", Spring AI runs your method, sends the result back, and the model writes the final answer.

```java
public class JobTools {

    private final Map<String, Integer> openings = Map.of("java", 12, "python", 7, "react", 4);

    @Tool(description = "Get today's date")
    public String today() {
        System.out.println(">> tool today() called");
        return LocalDate.now().toString();
    }

    @Tool(description = "Get the number of open job positions for a technology")
    public int openPositions(@ToolParam(description = "technology name, e.g. java") String tech) {
        System.out.println(">> tool openPositions(" + tech + ") called");
        return openings.getOrDefault(tech.toLowerCase(), 0);
    }
}

@GetMapping("/tools")
public String tools(@RequestParam String q) {
    return chatClient.prompt().user(q).tools(new JobTools()).call().content();
}
```

Real:

```
"How many open positions are there for Java?"  -> There are 12 open positions for Java.
"What is today's date?"                         -> Today's date is December 18, 2026.
same question WITHOUT tools                     -> Today's date is **2023-10-05**.        (made up)
console: >> tool openPositions(java) called
         >> tool today() called
```

- The **descriptions** are what the model reads to decide when to call a tool — write them clearly.
- The model must support tools (Qwen3, Llama 3.1+, GPT-4o, Claude… do; some small models don't).
- Tools run **your** code with arguments chosen by the model: validate them, and be careful with tools that change data (the model can be tricked by prompt injection).
- **MCP** (Model Context Protocol, by Anthropic, 2024) standardizes tools across apps: `spring-ai-starter-mcp-server` exposes your `@Tool`s to any MCP client (Claude Desktop, IDEs), and `spring-ai-starter-mcp-client` lets your app use other MCP servers' tools.

---

## 16. Thinking models (preview of the next part)

Reasoning models (DeepSeek-R1, Qwen3) "think" before answering. Spring AI 2.x exposes the reasoning separately:

```java
ChatResponse r = chatClient.prompt().user(q)
        .options(OllamaChatOptions.builder().enableThinking())
        .call().chatResponse();
r.getResult().getOutput().getMetadata().get("thinking");   // the reasoning
r.getResult().getOutput().getText();                       // the final answer
```

Real (`q=Is 17 a prime number? Answer yes or no.`):

```
"metadataKeys": ["messageType","thinking"],
"thinking": "Okay, so the user is asking if 17 is a prime number. Let me think. First, I remember that a prime number is a
             number greater than 1 that has no divisors other than 1 and itself. ... checking up to 4. Dividing 17 by 2
             gives 8.5 ... Dividing by 3 gives 5.666... ..."
```

Thinking improves answers to logic/maths questions, but costs many more tokens and time. The demo turned it off by default (`disableThinking()`), which is why answers took 1–7 s instead of about 20 s.

---

## 17. Advisors, observability, production notes

- **Advisors** wrap a call (like servlet filters/AOP): `MessageChatMemoryAdvisor`, `QuestionAnswerAdvisor`, `SimpleLoggerAdvisor` (logs requests/responses at DEBUG: `logging.level.org.springframework.ai.chat.client.advisor=debug`), safeguard advisors, your own (`CallAdvisor`/`StreamAdvisor`).
- **Observability**: with Actuator, Spring AI publishes Micrometer metrics such as `gen_ai.client.token.usage` and traces per call.
- **Retries**: `spring-ai-retry` retries transient errors (429 rate limits, 5xx). A 401 bad key is `NonTransientAiException` and is not retried (seen above).
- **Timeouts**: LLM calls take seconds to minutes; set HTTP client timeouts and don't block request threads forever (streaming helps; virtual threads `spring.threads.virtual.enabled=true` too).
- **Cost and abuse**: an open `/chat` endpoint on the internet = anyone spends your API credit. Add authentication (part 17/18) and rate limits, and cap `maxTokens`.
- **Never trust output**: validate structured output, escape it before showing it in HTML, and don't execute generated code or SQL blindly.

---

## 18. Running the examples

```bash
ollama pull qwen3:0.6b
ollama pull nomic-embed-text
mvn clean package -DskipTests
java -jar target/spring-ai-demo-0.0.1-SNAPSHOT.jar          # same command in all three shells
```

Calling endpoints with spaces in the question:

```bash
curl -G "localhost:8094/ai/chat" --data-urlencode "q=What is Spring AI?"           # Linux/macOS/Git Bash
curl -N -G "localhost:8094/ai/stream" --data-urlencode "q=Count to 5"              # -N = don't buffer the stream
```
```bat
curl -G "localhost:8094/ai/chat" --data-urlencode "q=What is Spring AI?"
```
```powershell
curl.exe -G "localhost:8094/ai/chat" --data-urlencode "q=What is Spring AI?"
Invoke-RestMethod "http://localhost:8094/ai/chat?q=$([uri]::EscapeDataString('What is Spring AI?'))"
```

The lecturer's app with cloud keys (PowerShell example; use `export`/`set` in the other shells):

```powershell
$env:SPRING_AI_OPENAI_API_KEY = "sk-..."
$env:SPRING_AI_ANTHROPIC_API_KEY = "sk-ant-..."
java -jar target/SpringAIDemo-0.0.1-SNAPSHOT.jar
```

React UI: `cd src/main/llm-comparison-ui`, `npm install`, `npm run dev`.

To free disk space later: `ollama rm qwen3:0.6b` and `ollama rm nomic-embed-text`. (I left both installed because the next part uses Ollama.)

---

## 19. Common errors

| Error | Cause | Fix |
|---|---|---|
| `OpenAI API key must be set. Use the connection property: spring.ai.openai.api-key ...` (startup) | OpenAI starter on the classpath with no key | set the key (env var) or remove the starter |
| `401 ... "Incorrect API key provided"` / `"invalid_api_key"` | wrong/revoked OpenAI key | new key, check the env var |
| `401 ... "authentication_error","message":"invalid x-api-key"` | wrong Anthropic key | same |
| `429` / `insufficient_quota` | rate limit or no credit | add billing credit, slow down (retries handle short 429s) |
| `[404] Not Found - {"error":"model 'deepseek-r1:14b' not found"}` | model not pulled in Ollama | `ollama pull <model>` or `pull-model-strategy=when_missing` |
| `Connection refused` to `localhost:11434` | Ollama not running | start Ollama (`ollama serve` / the app) |
| `required a single bean, but 3 were found` (chatClientBuilder) | several model starters + injecting `ChatClient.Builder` | `ChatClient.create(specificModel)`, `@Primary`, or `spring.ai.chat.client.enabled=false` |
| `'dependencies.dependency.version' ... is missing` | artifact name not in this BOM version (old milestone names, `spring-ai-advisors-vector-store` in 2.x) | use the current names (section 2) |
| Deprecated property warnings / model setting ignored | `spring.ai.ollama.chat.options.model` in 2.x | `spring.ai.ollama.chat.model` |
| 400 for prompts containing `/`; text after `?` missing | prompt in the URL path | `@RequestParam` or POST body |
| Very slow answers / timeouts | big model on CPU, thinking enabled | smaller model, GPU, `disableThinking()`, streaming, longer timeouts |
| `entity(...)` throws a JSON parse error | model didn't return valid JSON (common with tiny models) | better model, lower temperature, retry, simpler schema |
| Model "forgets" earlier messages | no memory advisor, or different conversation id | `MessageChatMemoryAdvisor` + a stable `CONVERSATION_ID` |
| Tool never called | model without tool support / vague description | tool-capable model, clear `@Tool(description=...)` |

---

## Quick Revision

| Topic | Key point |
|---|---|
| LLM | Predicts next tokens; prompt, system prompt, tokens, context window, temperature; can hallucinate |
| Cloud vs local | OpenAI/Anthropic need paid API keys; Ollama runs open models locally on port 11434 |
| Spring AI | Portable Spring API over many AI providers; 1.0 GA May 2025; 2.x on Boot 4 (2.1.1 = Boot 4.2.1) |
| Starters | Milestones `spring-ai-openai-spring-boot-starter` → now `spring-ai-starter-model-openai` (+ `-anthropic`, `-ollama`); always the `spring-ai-bom` |
| Properties | `spring.ai.openai.api-key`, `spring.ai.anthropic.api-key`, `spring.ai.ollama.chat.model` (2.x; `chat.options.model` deprecated) |
| Lecturer's path | `chatModel.call(msg)` → `ChatClient.create(model).prompt(msg).call().content()` → `.chatResponse()` metadata |
| Multiple models | Auto `ChatClient.Builder` fails ("3 were found") → `ChatClient.create(model)` |
| ChatClient | `prompt().system().user().options().advisors().tools().call()/stream()` → `content()/chatResponse()/entity()` |
| Metadata | `getMetadata().getModel()`, `getUsage().getPromptTokens()/getCompletionTokens()` |
| Options | temperature, maxTokens, model; per-request builder (`ChatOptions.builder()`) overrides defaults |
| Templates | `PromptTemplate("... {var} ...").create(Map)`; `.user(u -> u.text(...).param(...))` |
| Structured output | `.entity(Movie.class)` / `ParameterizedTypeReference<List<Movie>>` (JSON schema + Jackson) |
| Streaming | `.stream().content()` → `Flux<String>`, `text/event-stream` |
| Memory | `MessageWindowChatMemory` + `MessageChatMemoryAdvisor` + `ChatMemory.CONVERSATION_ID` |
| Embeddings | `EmbeddingModel.embed(text)` → `float[]` (768 dims for nomic-embed-text); cosine similarity |
| Vector store | `SimpleVectorStore` (demo), PGVector etc.; `similaritySearch(topK)` |
| RAG | `QuestionAnswerAdvisor(vectorStore)` adds retrieved docs to the prompt → grounded answers |
| Tools | `@Tool(description)` methods + `.tools(obj)`; model asks, Spring runs, model answers; MCP |
| Thinking | `OllamaChatOptions.builder().enableThinking()`; reasoning in message metadata `"thinking"` |
| Safety | Keys in env vars, auth + rate limits on endpoints, validate output, beware prompt injection |

---

## Check Yourself

1. What is a token, and why do tokens matter?
<details><summary>Answer</summary>A piece of text (~¾ of an English word) that models read and write. Context windows, limits and API pricing are all counted in tokens.</details>

2. What does temperature control? What did the real test show at temperature 0?
<details><summary>Answer</summary>Randomness of token choice: 0 = focused/most likely, higher = more varied. At 0 the answer was almost always "Java Learn", but one early call differed — near-deterministic, not guaranteed.</details>

3. Give two advantages of Ollama over a cloud API, and one disadvantage.
<details><summary>Answer</summary>Free and private (data stays local), works offline. Disadvantages: smaller/weaker models, slow without a good GPU (22 s for 141 tokens here on CPU), needs disk/RAM.</details>

4. What is the main idea of Spring AI?
<details><summary>Answer</summary>A portable Spring API (ChatModel/ChatClient, EmbeddingModel, VectorStore, …) over many AI providers, with Boot auto-configuration, so switching providers is mostly configuration.</details>

5. The video uses `spring-ai-openai-spring-boot-starter`. What is it called since 1.0 GA, and why do you need the BOM?
<details><summary>Answer</summary><code>spring-ai-starter-model-openai</code>. The BOM keeps all Spring AI module versions in sync (and supplies them, so you omit versions).</details>

6. The lecturer's three-model app doesn't start without keys. What's the error and why?
<details><summary>Answer</summary><code>OpenAI API key must be set...</code>. Each starter auto-configures its model and requires its key at startup, even if you only use Ollama.</details>

7. Compare `chatModel.call(msg)`, `chatClient.prompt(msg).call().content()` and `.chatResponse()`.
<details><summary>Answer</summary>The first calls a specific model directly (String in/out). <code>ChatClient</code> is the fluent API with system prompts, options, advisors, tools, memory; <code>.content()</code> gives the text; <code>.chatResponse()</code> gives the full response with metadata (model, token usage, finish reason).</details>

8. Why does the lecturer use `ChatClient.create(model)` instead of injecting `ChatClient.Builder` in that project?
<details><summary>Answer</summary>With three ChatModel beans, the auto-configured builder can't choose one — startup fails with "required a single bean, but 3 were found". Creating the client from a specific model avoids that.</details>

9. Why is putting the prompt in the URL path (`/api/ollama/{message}`) a bad idea?
<details><summary>Answer</summary>An encoded <code>/</code> gives 400, a raw <code>?</code> cuts the prompt, URLs have length limits, and prompts end up in logs. Use a request parameter or a POST body.</details>

10. How do you read the token usage of a call?
<details><summary>Answer</summary><code>chatResponse.getMetadata().getUsage().getPromptTokens()</code> / <code>getCompletionTokens()</code> / <code>getTotalTokens()</code>.</details>

11. How do you fill variables into a prompt?
<details><summary>Answer</summary><code>new PromptTemplate("... {type} ...").create(Map.of("type", ...))</code>, or inline <code>.user(u -&gt; u.text("... {director}").param("director", d))</code>.</details>

12. How does `.entity(...)` turn a reply into Java objects, and what still needs checking?
<details><summary>Answer</summary>Spring AI adds JSON-format instructions (a schema from your record/class) to the prompt and parses the reply with Jackson. The structure can be right while the data is wrong (Dark Knight Rises "2016") — validate values.</details>

13. How do you stream an answer to the browser?
<details><summary>Answer</summary><code>chatClient.prompt().user(q).stream().content()</code> returns <code>Flux&lt;String&gt;</code>; return it from a controller with <code>produces = TEXT_EVENT_STREAM_VALUE</code> (Server-Sent Events).</details>

14. LLMs are stateless. How does Spring AI make a chatbot remember the user's name?
<details><summary>Answer</summary>A <code>ChatMemory</code> (e.g. <code>MessageWindowChatMemory</code>) plus <code>MessageChatMemoryAdvisor</code> re-sends the conversation's previous messages on every call, keyed by <code>ChatMemory.CONVERSATION_ID</code>.</details>

15. Why did `id=kiran` not know the name Navin gave?
<details><summary>Answer</summary>Memory is stored per conversation id; kiran's conversation has no history.</details>

16. What is an embedding? What did dog/puppy vs dog/database show?
<details><summary>Answer</summary>A vector (here 768 numbers) representing meaning. Similar meanings give higher cosine similarity: dog/puppy 0.79 vs dog/database 0.415.</details>

17. Explain the RAG flow in one sentence each step.
<details><summary>Answer</summary>Embed and store your documents in a vector store; for a question, find the most similar chunks; add them to the prompt as context; the LLM answers using that context.</details>

18. Without RAG the model said job posts stay "12 months"; with RAG "45 days". Why?
<details><summary>Answer</summary>The model never saw the portal's rules, so it invented an answer. <code>QuestionAnswerAdvisor</code> retrieved the "45 days" document and put it into the prompt.</details>

19. How does tool calling work, and what decides whether a tool is used?
<details><summary>Answer</summary>The model replies with a request to call a tool with arguments; Spring AI runs your <code>@Tool</code> method and sends the result back; the model writes the final answer. The model decides based on the tool's name, description and parameters — and it must be a tool-capable model.</details>

20. Why did the model say today is 2023-10-05 without tools?
<details><summary>Answer</summary>It has no clock — it only predicts text from training data. The <code>today()</code> tool gave it the real date.</details>

21. What is a thinking model, and where does Spring AI 2.x put the reasoning?
<details><summary>Answer</summary>A model that writes out reasoning before the answer (DeepSeek-R1, Qwen3). With <code>enableThinking()</code>, the reasoning is in the assistant message's metadata under <code>"thinking"</code>, separate from <code>getText()</code>.</details>

22. Name three things to do before exposing an AI endpoint on the internet.
<details><summary>Answer</summary>Keep API keys out of code (env vars/secrets); require authentication and add rate limits / max tokens (cost); validate and escape model output and beware prompt injection, especially with tools.</details>
