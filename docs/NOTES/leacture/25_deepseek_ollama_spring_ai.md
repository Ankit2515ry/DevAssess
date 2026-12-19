# DeepSeek Open Source Using Ollama and Spring AI

- **Video:** [starts at 51:47:59](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=186479s)
- **Lecturer's code:** [navinreddy20/SpringAI-Ollama-master](https://github.com/navinreddy20/SpringAI-Ollama-master) (January 2025):
  - Spring Boot 3.4.1, `<java.version>23</java.version>`, **Spring AI 1.0.0-M4**, only the Ollama starter;
  - one `HelloController` (`GET /api/{chat}`) using `ChatClient.Builder`;
  - `spring.ai.ollama.chat.options.model=deepseek-r1:32b`;
  - a Vite + React chat page in `src/main/vite-project`.
- **Tested here with:** JDK 25, Ollama 0.40.23 (CPU), and **`deepseek-r1:1.5b`**, which I pulled (1.1 GB; the lecturer's `32b` is 20 GB).
  1. The lecturer's app ran **unchanged**.
  2. DeepSeek was also run through Ollama's REST API, Ollama's OpenAI-compatible API, and the Spring AI **2.1.1** demo from part 24 (thinking, streaming, tool calling).
  3. A custom model was built from a `Modelfile`.

  All outputs are real.

This part builds directly on part 24 (Spring AI, Ollama, `ChatClient`) — read that first.

---

## 1. What DeepSeek is

**DeepSeek** is a Chinese AI company (Hangzhou, founded 2023 by Liang Wenfeng, funded by the hedge fund High-Flyer). It became world news in January 2025:

| Date | Release | Why it mattered |
|---|---|---|
| Dec 2024 | **DeepSeek-V3** | 671B-parameter **Mixture-of-Experts** model, only **37B active per token** (Ollama's description, real: "671B total parameters with 37B activated for each token"); reported training cost far below US labs' |
| **20 Jan 2025** | **DeepSeek-R1** | A **reasoning model** close to OpenAI's o1 on maths/code benchmarks, released with **open weights under the MIT licence**, plus small "distilled" versions anyone can run |
| 27 Jan 2025 | — | DeepSeek's app topped app-store charts; Nvidia's stock fell about 17% in one day on fears that frontier AI needs far fewer GPUs |
| 2025 → today | R1-0528 update, V3.1 ("hybrid model that supports both thinking mode and non-thinking mode"), and newer models now listed on Ollama: `deepseek-v4-pro` ("frontier Mixture-of-Experts model … three reasoning modes"), `deepseek-v4.1-flash`, `deepseek-ocr` | |

What the lecture is about: **you can run a strong reasoning model on your own machine, for free and privately, and call it from Java with Spring AI** — no API key, no data leaving your computer.

### Open source vs open weights

- **Open weights**: the trained model files can be downloaded and run (DeepSeek-R1: yes). Real `ollama show` output: `License: MIT License, Copyright (c) 2023 DeepSeek` — commercial use is allowed.
- **Fully open source** would also include training data and the training code; DeepSeek publishes papers and weights, but not the full training data. "Open source model" in the video means open weights.
- Closed models (GPT, Claude, Gemini) can only be used through the provider's API.

### Mixture-of-Experts (MoE)

Instead of one giant network where every parameter works on every token, an MoE model has many "expert" sub-networks and a router that picks a few per token. 671B parameters total, but only 37B are computed per token → much cheaper to run than a dense 671B model (but all 671B must still be in memory: the full model is 404 GB on Ollama).

C++ comparison: like a `switch` that dispatches each input to a few specialised functions instead of calling all of them.

---

## 2. Reasoning ("thinking") models

A normal LLM starts writing the answer immediately. A **reasoning model** is trained (DeepSeek used large-scale **reinforcement learning**) to first write out a **chain of thought** — try approaches, check its work — and then give the final answer.

- Better at maths, logic, code, multi-step problems.
- Slower and more expensive: many extra tokens.
- DeepSeek-R1 writes its reasoning between `<think>` … `</think>`. **Ollama now separates this** into a `thinking` field (older Ollama, as in the January 2025 video, left the tags inside the answer text).

Real example via Ollama's API (`deepseek-r1:1.5b`, temperature 0):

```
Q: A train travels 60 km in 45 minutes. What is its speed in km/h? Give the final number.

thinking (489 chars): "First, I need to determine the speed of the train in kilometers per hour. The train covers
                       60 kilometers in 45 minutes. Since speed is calculated as distance ..."
content: "... calculated as **distance divided by time**. \( \text{Speed} = \frac{60 \text{ km}}{0.75 \text{ hours}} \)
          4. **Perform the Division:** \( \frac{60}{0.75} = 80 \text{ km/h} \)  **Final Answer:** \[ \boxed{80} \]"

prompt 29 tokens, output 372 tokens; first call 48.6 s (17.4 s of it loading the model), 24.4 tokens/s
```

Correct (80 km/h), and in LaTeX (`\frac`, `\boxed{}`) — R1 was trained heavily on maths, so the UI should render Markdown/LaTeX or you'll see raw backslashes.

**Thinking can't be switched off for R1.** The same request with `"think": false` gave the **same 372 tokens and the same 489-character `thinking`** (only faster, 108.8 tokens/s, because the model was already loaded). Through Spring AI with `disableThinking()` it also still used 427 completion tokens for a yes/no question (section 8). R1 always reasons. Models that do support switching: Qwen3, DeepSeek-V3.1 (hybrid).

Another real example of verbosity, via the OpenAI-compatible API: "What is 12*12? Only the number." → **377 completion tokens** (breaking 12×12 into (10+2)×(10+2)…). For quick factual answers, a non-reasoning model is faster and cheaper.

---

## 3. Which DeepSeek-R1 can you run? (sizes)

The small R1 models are **distilled**: DeepSeek used the big R1 to generate reasoning examples and fine-tuned existing open models (Qwen2.5 for 1.5B/7B/14B/32B, Llama for 8B/70B) on them. That's why the 1.5B model reports a Qwen architecture (real `ollama show deepseek-r1:1.5b`):

```
architecture        qwen2
parameters          1.8B
context length      131072
embedding length    1536
quantization        Q4_K_M
Capabilities: tools, thinking, completion
License: MIT License
```

Ollama tags (real, from ollama.com/library/deepseek-r1/tags):

| Tag | Download size | Context | Runs on (rough guide) |
|---|---|---|---|
| `deepseek-r1:1.5b` | 1.1 GB | 128K | any laptop (used here) |
| `deepseek-r1:7b` | 4.7 GB | 128K | 8 GB RAM; GPU helps |
| `deepseek-r1:8b` (= `latest`) | 5.2 GB | 128K | 8–16 GB RAM |
| `deepseek-r1:14b` (part 24's repo) | 9.0 GB | 128K | 16 GB RAM or a GPU with ~10 GB+ |
| `deepseek-r1:32b` (this repo) | 20 GB | 128K | 32 GB RAM / a 24 GB GPU |
| `deepseek-r1:70b` | 43 GB | 128K | workstation GPUs |
| `deepseek-r1:671b` (the real R1) | 404 GB | 160K | server clusters |

`Q4_K_M` quantization ≈ 4 bits per weight, which is why 1.8B parameters fit in 1.1 GB. Rule of thumb: the model file must fit in RAM (better: GPU memory) with room to spare; otherwise it's extremely slow. Quality grows with size: the 1.5B is great for learning the tooling but makes many mistakes (sections 6–9).

---

## 4. Running DeepSeek with Ollama

```bash
ollama pull deepseek-r1:1.5b          # or: ollama run deepseek-r1:1.5b (pulls if missing, then chat)
ollama list
ollama show deepseek-r1:1.5b
ollama run deepseek-r1:1.5b "What is Spring Boot?"
ollama ps                              # loaded models (unloaded after 5 min idle by default)
ollama rm deepseek-r1:1.5b
```

Real `ollama list` after pulling:

```
NAME                       ID              SIZE      MODIFIED
deepseek-r1:1.5b           e0979632db5a    1.1 GB    Less than a second ago
nomic-embed-text:latest    0a109f422b47    274 MB    13 hours ago
qwen3:0.6b                 7df6b6e09427    522 MB    13 hours ago
```

Ollama's REST API (port 11434) — what Spring AI's Ollama starter calls:

```bash
curl http://localhost:11434/api/chat -d '{"model":"deepseek-r1:1.5b","stream":false,"messages":[{"role":"user","content":"Hello!"}]}'
```

PowerShell: `curl.exe` with the same arguments, or `Invoke-RestMethod -Method Post http://localhost:11434/api/chat -Body '{...}' -ContentType 'application/json'`.

Useful Ollama environment variables (set them before starting Ollama):

| Variable | Use |
|---|---|
| `OLLAMA_HOST` | address/port to listen on (`0.0.0.0:11434` to allow other machines — careful, there's no authentication) |
| `OLLAMA_MODELS` | where models are stored (move them to another drive) |
| `OLLAMA_KEEP_ALIVE` | how long a model stays loaded (default 5m; `-1` = forever) |
| `OLLAMA_CONTEXT_LENGTH` | default context size |

Ollama in Docker (part 22): `docker run -d -v ollama:/root/.ollama -p 11434:11434 --name ollama ollama/ollama`, then `docker exec -it ollama ollama pull deepseek-r1:1.5b`.

---

## 5. The lecturer's project

`pom.xml` (key parts):

```xml
<parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>3.4.1</version>
</parent>
<properties>
    <java.version>23</java.version>
    <spring-ai.version>1.0.0-M4</spring-ai.version>
</properties>
<dependencies>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-web</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.ai</groupId>
        <artifactId>spring-ai-ollama-spring-boot-starter</artifactId>   <!-- now: spring-ai-starter-model-ollama -->
    </dependency>
</dependencies>
<!-- spring-ai-bom ${spring-ai.version} in dependencyManagement -->
<repositories>
    <repository>
        <id>spring-milestones</id>      <!-- milestone versions used to live only here (repo.spring.io/milestone) -->
        ...
    </repository>
</repositories>
```

- `java.version` 23 needs JDK 23+ to compile (built fine with JDK 25).
- Milestone builds (`-M4`) were published to Spring's milestone repository, hence the `<repositories>` block. Stable versions (1.0.0+) come from Maven Central, so it's no longer needed.

`application.properties`:

```properties
spring.application.name=SpringAI-Ollama
#spring.ai.ollama.base-url=http://localhost:11434
spring.ai.ollama.chat.options.model=deepseek-r1:32b
```

- `base-url` is commented out because `http://localhost:11434` is the default. Set it if Ollama runs elsewhere (another machine, a Docker container on a network).
- To switch models, change only this property. That's the main point of the lecture: the Java code doesn't change between DeepSeek, Llama, Gemma, Qwen…
- In Spring AI 2.x the property is `spring.ai.ollama.chat.model` (`chat.options.model` is deprecated — part 24).

The controller:

```java
@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class HelloController {

    private final ChatClient chatClient;

    public HelloController(ChatClient.Builder chatClient) {     // single model → the auto-configured builder works
        this.chatClient = chatClient.build();
    }

    @GetMapping("/{chat}")
    public ResponseEntity<String> promptWithPathVariable(@PathVariable String chat) {
        try {
            String response = chatClient
                    .prompt(chat)
                    .call()
                    .content();
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Error: " + e.getMessage());
        }
    }
}
```

### Real runs

**As committed (`deepseek-r1:32b`, not pulled):** started in 2.1 s, then:

```
GET /api/hi  ->  [400]  Error: [404] Not Found - {"error":"model 'deepseek-r1:32b' not found"}
```

The `try/catch` turns every failure into **400 Bad Request**, but a missing model or Ollama being down is a **server** problem (500/503); 400 means "the client sent something wrong". Also, returning `e.getMessage()` to the browser exposes internal details. Better: a `@RestControllerAdvice` that logs the exception and returns a 503 with a short message.

**With `--spring.ai.ollama.chat.options.model=deepseek-r1:1.5b`:**

```
GET /api/What%20is%20Spring%20Boot%3F%20Answer%20in%20two%20sentences.   (5 s)  [200]

Spring Boot is a component abstraction layer in the Spring Framework that simplifies component creation and
management, enabling faster development and better configuration management. It works with Spring Security for
security features and supports microservices architecture, providing a scalable and efficient solution for Java applications.
```

- The answer **contains no `<think>` text**. Current Ollama sends the reasoning in a separate field, and Spring AI M4 only reads `content`, so the reasoning is silently dropped. In the video (Ollama of January 2025) the `<think>…</think>` block appeared at the start of the response in the UI.
- Quality: "component abstraction layer" is not a good description of Spring Boot (it's an opinionated way to build Spring apps with auto-configuration, starters and an embedded server). A 1.5B model sounds confident but is often wrong. The 14B/32B the lecturer used are much better.
- The URL-path prompt has the same problems as part 24 (encoded `/` → 400, raw `?` cuts the prompt).

---

## 6. The React chat page (`src/main/vite-project`)

A **Vite** + React 18 app (Vite replaced Create React App as the usual way to start React projects):

```jsx
const handleSubmit = async (e) => {
  e.preventDefault()
  if (!message.trim()) return
  setLoading(true)
  setError('')
  try {
    const encodedMessage = encodeURIComponent(message)
    const response = await fetch(`http://localhost:8080/api/${encodedMessage}`)
    if (!response.ok) {
      throw new Error('Failed to get response')
    }
    const data = await response.text()
    setResponse(data)
  } catch (err) {
    setError(err.message)
  } finally {
    setLoading(false)
  }
}
```

- Title "Telusko AI Chat", one input + Send button, the answer shown in a `<p>`.
- `encodeURIComponent` encodes `?` and `/` — the `/` then fails with 400 on the server (part 24).
- On any non-2xx it shows only "Failed to get response" — the server's real message (e.g. model not found) is thrown away.
- The answer is shown as plain text in a `<p>`. R1's Markdown/LaTeX (`**bold**`, `\boxed{80}`) appears raw. Use a Markdown renderer (e.g. `react-markdown` + KaTeX). In the 2025 video, the `<think>` block also appeared here.
- No streaming: with a reasoning model the user waits for all the thinking before seeing anything.

Run:

```bash
cd src/main/vite-project
npm install
npm run dev          # http://localhost:5173  (same in all three shells)
```

`@CrossOrigin(origins = "*")` on the controller lets the page on port 5173 call port 8080.

---

## 7. Handling `<think>` tags yourself

With some providers and older Ollama versions the reasoning is part of the text:

```
<think>
Okay, the user is asking ...
</think>

Spring Boot is ...
```

Strip it on the server (Java) before returning:

```java
String answer = chatClient.prompt(q).call().content();
String clean = answer.replaceAll("(?s)<think>.*?</think>", "").strip();   // (?s) = '.' also matches newlines
```

Or show it collapsible in the UI (like the DeepSeek web app's "Thought for 12 seconds").

---

## 8. DeepSeek with Spring AI 2.1.1: thinking, streaming, tools

The part-24 demo (Spring AI 2.1.1, Spring Boot 4.2.1) was started with only one changed property:

```bash
java -jar target/spring-ai-demo-0.0.1-SNAPSHOT.jar --spring.ai.ollama.chat.model=deepseek-r1:1.5b
```

### Reading the reasoning separately

```java
ChatResponse r = chatClient.prompt().user(q)
        .options(OllamaChatOptions.builder().enableThinking())
        .call().chatResponse();
String thinking = (String) r.getResult().getOutput().getMetadata().get("thinking");
String answer   = r.getResult().getOutput().getText();
```

Real (`q=Is 91 a prime number? Answer yes or no.`):

```
keys:     ['messageType', 'thinking']
thinking: "Okay, so the question is whether 91 is a prime number. Hmm, let's break this down. I remember that a prime number
           is a number greater than 1 that has no positive divisors other than 1 and itself. ... First, I'll try dividing 91
           by small prime numbers like 2, 3, 5, 7, etc. Let's start with 2. 91 divided by 2 is 45.5 ..."
text:     "No, 91 is not a prime number. It can be divided evenly by 7 and 13."
```

Correct (91 = 7 × 13 — a classic trap, since it "looks" prime).

With the client's default `disableThinking()` (`/ai/meta`), the answer was the same but metadata showed **`completionTokens: 427`** for a yes/no question → R1 thought anyway (section 2).

### Streaming

```
data: |data: |data: ||data: Bonjour||data:  par||data: !||
```

The first events are **empty**: the model is thinking, and `.stream().content()` only carries answer text. A UI should show "thinking…" until real text arrives (or stream `chatResponse()` and read the thinking chunks). The answer itself, "Bonjour par!", is garbled — again the tiny model.

### Tool calling: R1-1.5B didn't use the tool

```
GET /ai/tools?q=How many open positions are there for Java?   (same JobTools as part 24)

-> The term "positions" in this context might be a bit confusing since Java isn't a company or company name. However,
   if you're asking about open positions in programming, I can't provide a specific number ...
(no ">> tool openPositions" line in the log → the tool was never called)
```

Ollama lists `tools` as a capability, but the 1.5B distill didn't call it. With the same code, `qwen3:0.6b` called `openPositions(java)` and answered "12" (part 24). Lesson: **pick the model for the job** — reasoning models for maths and logic, tool-trained models for agents and tools. Test with your actual model.

---

## 9. Other ways to call DeepSeek from Spring

### a) Ollama's OpenAI-compatible API

Ollama also speaks the OpenAI API at `/v1`. Real:

```bash
curl localhost:11434/v1/chat/completions -H "Content-Type: application/json" -H "Authorization: Bearer ollama" \
  -d '{"model":"deepseek-r1:1.5b","temperature":0,"messages":[{"role":"user","content":"What is 12*12? Only the number."}]}'
```

```
object: chat.completion | model: deepseek-r1:1.5b
usage: {'prompt_tokens': 16, 'completion_tokens': 377, 'total_tokens': 393, ...}
message keys: ['role', 'content', 'reasoning']          <- reasoning in its own field
GET /v1/models -> ['deepseek-r1:1.5b', 'nomic-embed-text:latest', 'qwen3:0.6b']
```

So the **OpenAI starter** can talk to Ollama too:

```properties
spring.ai.openai.base-url=http://localhost:11434
spring.ai.openai.api-key=ollama            # any non-empty value; Ollama ignores it
spring.ai.openai.chat.options.model=deepseek-r1:1.5b
```

The same works for other OpenAI-compatible servers (LM Studio, vLLM, Groq, OpenRouter…).

### b) DeepSeek's own cloud API

DeepSeek also sells API access to its full-size models (https://platform.deepseek.com, base URL `https://api.deepseek.com`, OpenAI-compatible, pay per token, much cheaper than many competitors). Spring AI has a dedicated starter — real, in the 2.1.1 BOM:

```xml
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-starter-model-deepseek</artifactId>
</dependency>
```

```properties
spring.ai.deepseek.api-key=${DEEPSEEK_API_KEY}
spring.ai.deepseek.chat.model=deepseek-chat         # or the reasoning model; check DeepSeek's docs for current names
```

(Real config metadata: `spring.ai.deepseek.api-key`, `base-url`, `chat.model`; `chat.options.model` is deprecated as for Ollama.)

### Local vs DeepSeek cloud: privacy

| | Local (Ollama) | DeepSeek API / app |
|---|---|---|
| Where prompts go | nowhere — your machine | DeepSeek's servers (in China; subject to Chinese law). Several governments and companies restrict the app for this reason |
| Model | distilled small models (or the full one with huge hardware) | full-size latest models |
| Cost | your hardware | per token |

Running the open weights locally is exactly why the video presents DeepSeek this way: the model's knowledge, but your data stays private. The open weights themselves don't send anything anywhere. Like any model, they carry the biases of their training — e.g. R1 is known to avoid politically sensitive topics about China.

---

## 10. Customizing a model with a `Modelfile`

A `Modelfile` creates your own named model with a fixed system prompt and parameters (like a Dockerfile for models):

```
FROM deepseek-r1:1.5b
PARAMETER temperature 0.3
PARAMETER num_ctx 4096
SYSTEM """You are Telusko Tutor. You teach Java and Spring Boot to beginners. Always answer in at most 3 short sentences."""
```

```bash
ollama create telusko-tutor -f Modelfile
ollama list                                   # telusko-tutor:latest  1.1 GB
ollama show telusko-tutor --modelfile
```

Real `--modelfile` output (Ollama adds R1's stop tokens itself):

```
SYSTEM You are Telusko Tutor. You teach Java and Spring Boot to beginners. Always answer in at most 3 short sentences.
PARAMETER num_ctx 4096
PARAMETER stop <｜begin▁of▁sentence｜>
PARAMETER stop <｜end▁of▁sentence｜>
PARAMETER stop <｜User｜>
PARAMETER stop <｜Assistant｜>
PARAMETER temperature 0.3
```

Real answer to "What is dependency injection?": three sentences as instructed, after **3,834 characters of thinking** — "Dependency injection is a Java programming technique where each class is told exactly which dependencies it needs to function. It uses an injection pool to store all dependencies, ..." ("injection pool" is invented; DI means objects receive their dependencies from outside — the Spring container, part 12 — instead of creating them).

`telusko-tutor` shows 1.1 GB but **shares** the same weights blob with `deepseek-r1:1.5b`, so no extra disk is used. Use it from Spring with `spring.ai.ollama.chat.model=telusko-tutor`. (I deleted it again with `ollama rm telusko-tutor`.)

---

## 11. Running everything

```bash
ollama pull deepseek-r1:1.5b                           # or 7b/8b/14b if your machine can handle it
cd SpringAI-Ollama-master
./mvnw clean package -DskipTests                        # Windows: mvnw.cmd clean package -DskipTests
java -jar target/SpringAI-Ollama-0.0.1-SNAPSHOT.jar --spring.ai.ollama.chat.options.model=deepseek-r1:1.5b
```

PowerShell: quote the `-D` (`"-DskipTests"`), and `.\mvnw.cmd`.

Call it:

```bash
curl "http://localhost:8080/api/What%20is%20Java%3F"           # bash / cmd
```
```powershell
curl.exe "http://localhost:8080/api/What%20is%20Java%3F"
Invoke-RestMethod "http://localhost:8080/api/$([uri]::EscapeDataString('What is Java?'))"
```

Then the UI: `cd src/main/vite-project`, `npm install`, `npm run dev` → http://localhost:5173.

Free the disk space later: `ollama rm deepseek-r1:1.5b` (also `qwen3:0.6b`, `nomic-embed-text` from part 24).

---

## 12. Common errors

| Symptom | Cause | Fix |
|---|---|---|
| `Error: [404] Not Found - {"error":"model 'deepseek-r1:32b' not found"}` (shown as 400) | model in properties not pulled | `ollama pull deepseek-r1:32b` or use a size you have |
| `Connection refused` / `I/O error on POST request for "http://localhost:11434/api/chat"` | Ollama not running, or a different host/port | start Ollama; set `spring.ai.ollama.base-url` |
| Extremely slow, or the PC freezes | model too big for RAM/GPU (e.g. 32b on a 16 GB laptop) | smaller tag (1.5b/7b/8b), close other apps |
| Request times out | long reasoning on CPU | bigger timeouts, streaming, smaller model, or a non-reasoning model |
| `<think>…</think>` text in the answer | older Ollama/other provider puts reasoning in the content | strip with `(?s)<think>.*?</think>`, or update Ollama/Spring AI and read the `thinking` metadata |
| Reasoning missing completely | old Spring AI ignores Ollama's separate `thinking` field | Spring AI 2.x: `enableThinking()` + `getMetadata().get("thinking")` |
| `think:false` / `disableThinking()` has no effect | DeepSeek-R1 always reasons | accept it, or use a hybrid model (Qwen3, DeepSeek-V3.1) |
| Raw `\boxed{80}`, `**text**` in the page | R1 answers in Markdown/LaTeX | render Markdown + KaTeX, or ask for plain text |
| Tool never called | model not good at tool calling (real: R1-1.5B) | a tool-trained model (Qwen3, Llama 3.1+) |
| `invalid target release: 23` when building | JDK older than the pom's `java.version` 23 | install JDK 23+ or lower `java.version` |
| Milestone dependency not found | `-M4` artifacts not on Central at the time | keep the `spring-milestones` repository, or move to 1.0+ |
| Confident but wrong answers | small distilled model | larger model, RAG (part 24), verify facts |

---

## Quick Revision

| Topic | Key point |
|---|---|
| DeepSeek | Chinese AI lab; V3 (Dec 2024, 671B MoE, 37B active); **R1 (20 Jan 2025)**, open weights, **MIT licence** |
| Open weights | Download and run the model locally; training data not published |
| MoE | Router activates a few experts per token → cheaper compute, but all weights in memory |
| Reasoning model | Writes a chain of thought before answering; better at maths/logic, slower, more tokens |
| R1 thinking | Always on (`think:false` and `disableThinking()` had no effect); `<think>` tags or separate `thinking` field |
| Distilled sizes | 1.5b (1.1 GB), 7b, 8b (latest, 5.2 GB), 14b (9 GB), 32b (20 GB), 70b (43 GB), 671b (404 GB); based on Qwen/Llama |
| Ollama | `ollama pull/run/list/show/ps/rm`; REST on 11434 (`/api/chat`), OpenAI-compatible `/v1` |
| Lecturer's app | Spring AI 1.0.0-M4 + milestone repo, Java 23, `ChatClient.Builder`, `GET /api/{chat}`, model `deepseek-r1:32b` |
| Switching models | Only `spring.ai.ollama.chat.(options.)model` changes |
| Real findings | missing model → 400 (should be 5xx); no `<think>` with current Ollama + M4; 1.5B answers often wrong |
| UI | Vite React, `fetch` + `encodeURIComponent`, plain-text output, no streaming |
| Spring AI 2.x | `OllamaChatOptions.builder().enableThinking()`; reasoning in `getMetadata().get("thinking")` |
| Streaming | Empty events during thinking, then the answer |
| Tools | R1-1.5B didn't call the tool; Qwen3 did → choose the model per task |
| Other routes | OpenAI starter with `base-url=http://localhost:11434`; `spring-ai-starter-model-deepseek` for DeepSeek's cloud API |
| Privacy | Local = data stays on your machine; DeepSeek cloud = their servers |
| Modelfile | `FROM`, `PARAMETER`, `SYSTEM` → `ollama create name -f Modelfile` |

---

## Check Yourself

1. Why was DeepSeek-R1's release in January 2025 such big news?
<details><summary>Answer</summary>It matched top closed reasoning models (like OpenAI o1) on many benchmarks, was reportedly trained far more cheaply, and its weights were released under the MIT licence with small distilled versions anyone can run locally.</details>

2. What's the difference between "open weights" and fully open source?
<details><summary>Answer</summary>Open weights: the trained model files are downloadable and usable (R1, MIT licence). Fully open source would also publish the training data and code, which DeepSeek doesn't.</details>

3. What is a Mixture-of-Experts model? What do "671B total, 37B active" mean?
<details><summary>Answer</summary>A model made of many expert sub-networks with a router that uses only a few per token. It has 671B parameters in total, but each token is computed with only 37B of them, so it's cheaper to run, though all weights must still be loaded.</details>

4. What does a reasoning model do differently, and what's the cost?
<details><summary>Answer</summary>It writes a chain of thought (trying and checking steps) before the final answer, which helps maths/logic/code. It costs many more tokens and time (e.g. 377 tokens for "12*12, only the number").</details>

5. What does "distilled" mean for `deepseek-r1:1.5b`, and what evidence did `ollama show` give?
<details><summary>Answer</summary>A smaller existing model (here Qwen2.5-based) fine-tuned on reasoning examples generated by the big R1. <code>ollama show</code> reported architecture <code>qwen2</code>, 1.8B parameters.</details>

6. Which DeepSeek-R1 size would you choose on a 16 GB RAM laptop without a GPU, and why not 32b?
<details><summary>Answer</summary>1.5b–8b (1.1–5.2 GB) — they fit in memory with room to spare. 32b is a 20 GB download and won't fit in 16 GB, so it would swap and crawl or fail.</details>

7. What does Q4_K_M mean in `ollama show`?
<details><summary>Answer</summary>The quantization: weights stored with about 4 bits each, which shrinks the model (1.8B parameters → 1.1 GB) at a small quality cost.</details>

8. In the lecturer's project, what single change switches from DeepSeek to another model?
<details><summary>Answer</summary>The property <code>spring.ai.ollama.chat.options.model</code> (in 2.x: <code>spring.ai.ollama.chat.model</code>) — the Java code stays the same.</details>

9. Why does the lecturer's `pom.xml` have a `spring-milestones` repository?
<details><summary>Answer</summary>Spring AI 1.0.0-M4 was a milestone (pre-release) published in Spring's milestone repository, not (originally) on Maven Central.</details>

10. The app returned `400 Error: [404] Not Found - model 'deepseek-r1:32b' not found`. What's wrong with that response, apart from the missing model?
<details><summary>Answer</summary>400 means a client error, but this is a server-side problem (should be 500/503), and it exposes internal error text to the browser. Use a <code>@RestControllerAdvice</code> to log and return a proper status.</details>

11. In the video the UI showed `<think>…</think>` text; in the real run here it didn't. Why?
<details><summary>Answer</summary>Current Ollama returns reasoning in a separate <code>thinking</code> field instead of in the content, and Spring AI M4 only reads the content, so the reasoning is dropped.</details>

12. How do you remove `<think>` blocks from a string in Java?
<details><summary>Answer</summary><code>answer.replaceAll("(?s)&lt;think&gt;.*?&lt;/think&gt;", "").strip()</code> — <code>(?s)</code> makes <code>.</code> match newlines, <code>.*?</code> is non-greedy.</details>

13. How do you get DeepSeek's reasoning separately with Spring AI 2.x?
<details><summary>Answer</summary>Call with <code>.options(OllamaChatOptions.builder().enableThinking())</code>, take <code>.chatResponse()</code>, and read <code>getResult().getOutput().getMetadata().get("thinking")</code>; the answer is <code>getText()</code>.</details>

14. Does `"think": false` / `disableThinking()` stop DeepSeek-R1 from reasoning? What's the evidence?
<details><summary>Answer</summary>No. With <code>think:false</code> the output was identical (372 tokens, same 489-char thinking), and with <code>disableThinking()</code> a yes/no answer still used 427 completion tokens.</details>

15. Why did the streaming response start with empty `data:` events?
<details><summary>Answer</summary>The model was thinking first; <code>.stream().content()</code> only carries answer text, so the thinking phase produces empty chunks.</details>

16. The tool-calling endpoint worked with Qwen3 but not DeepSeek-R1-1.5B. What does that teach?
<details><summary>Answer</summary>Capabilities differ per model even when listed; reasoning models aren't necessarily good at tool use. Choose and test the model for the task (tool-trained models for agents).</details>

17. How can Spring AI's OpenAI starter talk to a local DeepSeek?
<details><summary>Answer</summary>Ollama exposes an OpenAI-compatible API at <code>/v1</code>: set <code>spring.ai.openai.base-url=http://localhost:11434</code>, any non-empty <code>api-key</code>, and the model <code>deepseek-r1:1.5b</code>.</details>

18. Which starter calls DeepSeek's own cloud API, and what's the privacy difference to Ollama?
<details><summary>Answer</summary><code>spring-ai-starter-model-deepseek</code> (with <code>spring.ai.deepseek.api-key</code>). The cloud API sends prompts to DeepSeek's servers; Ollama keeps everything on your machine.</details>

19. What does a `Modelfile` let you do? Give its three main instructions.
<details><summary>Answer</summary>Create a named custom model with built-in settings: <code>FROM</code> (base model), <code>PARAMETER</code> (temperature, num_ctx, …), <code>SYSTEM</code> (system prompt). Build with <code>ollama create name -f Modelfile</code>.</details>

20. Name three improvements for the lecturer's React chat page.
<details><summary>Answer</summary>Any three of: send the prompt in the query/POST body instead of the path; show the server's error message; render Markdown/LaTeX; stream the answer; show/hide the reasoning; keep a chat history.</details>
