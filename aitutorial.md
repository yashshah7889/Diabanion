# AI Integration with Spring Boot — A Beginner Tutorial
### From zero to a working AI-powered API, using YOUR project as the example

---

## Before We Start — The Big Picture

Let's say you want to add AI to your Spring Boot app. Most people assume this means:
- Installing some huge library
- Doing complex ML stuff
- Needing a PhD

**None of that is true.** AI integration in Spring Boot is just this:

```
Your App  →  sends a JSON HTTP request  →  AI provider (Groq / OpenAI / etc.)
          ←  gets a JSON response back   ←
```

That's it. You're calling an HTTP API. It's the same thing as calling a weather API or a payment gateway. The only "magic" is on the AI provider's side — you just send text in, you get text out.

---

## Part 1 — Understanding How AI Chat Works

### The conversation model

AI models like GPT or Llama don't think of input as a single question. They think of it as a **conversation made of messages**. Every message has two things: a **role** and **content**.

There are three roles:

| Role | Who sends it | Purpose |
|---|---|---|
| `system` | You (the developer) | Gives the AI its "personality" and rules — set once, applies to the whole conversation |
| `user` | The user (or you pretending) | The actual question or context |
| `assistant` | The AI | The AI's reply |

Here's what a real conversation looks like as JSON that you send to the API:

```json
{
  "messages": [
    {
      "role": "system",
      "content": "You are a nutritionist specialising in Type 1 Diabetes. Never suggest insulin doses."
    },
    {
      "role": "user",
      "content": "My glucose is 8 mmol/L. I'm about to eat pasta. How many carbs should I have?"
    }
  ]
}
```

The AI reads ALL the messages in order, then produces the next message (its reply).

**Why does this matter?** The `system` message is how you control what the AI does. A system message saying "You are a pirate" and one saying "You are a doctor" will produce completely different answers to the same user question. This is the most powerful lever you have.

In our project we have THREE different system messages — one for pre-meal advice, one for post-meal analysis, and one for bedtime sleep safety. The exact same AI model produces three completely different response styles depending on which system message we send.

---

### What are tokens?

AI APIs don't charge by the word — they charge by the **token**. A token is roughly 3/4 of a word. "Hello" = 1 token. "Hypoglycaemia" = 4 tokens (it gets split up).

Why does this matter for you as a developer?

1. **You pay per token** (or you hit a rate limit if free). More tokens = more cost.
2. **`max_tokens`** in your request caps how long the AI response can be. Set it too low and the AI cuts off mid-sentence. Set it too high and you waste money.
3. **The context window** is the maximum tokens the model can see at once (input + output combined). If you send a 10,000 token prompt, the AI has less room to write a response.

In our project we set `maxTokens: 500`. That's roughly 375 words — enough for a structured response without rambling.

---

### What is temperature?

Temperature controls how **creative vs predictable** the AI is. It's a number between 0 and 2.

- `temperature: 0.0` — The AI always picks the most likely next word. Very consistent. Predictable. Good for structured outputs.
- `temperature: 1.0` — The AI adds randomness. More varied, more "human" responses.
- `temperature: 2.0` — Very random. Often incoherent for serious tasks.

We use `temperature: 0.7` in our project. That's slightly toward the creative side, which gives the AI room to phrase advice naturally rather than sounding robotic, while still being consistent.

**Rule of thumb:**
- Factual extraction / structured JSON → `0.0–0.3`
- Advice / explanations / chat → `0.5–0.8`
- Creative writing / brainstorming → `0.8–1.2`

---

## Part 2 — Setting Up the HTTP Client in Spring Boot

### The old way vs the new way

Before Spring 6 (Spring Boot 3), everyone used `RestTemplate` to make HTTP calls. It works but the API is clunky. Spring 6 introduced `RestClient` — a modern, fluent API. We use `RestClient`.

### Step 1 — The Configuration Class

First you need to tell Spring: "here is a pre-configured HTTP client for the AI API." You do this with a `@Configuration` class and a `@Bean` method.

**`GroqConfig.java`** (from our project):

```java
@Configuration
public class GroqConfig {

    @Value("${groq.api.key}")      // reads from application.properties
    private String apiKey;

    @Bean
    public RestClient groqRestClient() {
        return RestClient.builder()
                .baseUrl("https://api.groq.com")                       // the API's base URL
                .defaultHeader("Authorization", "Bearer " + apiKey)   // auth header on every request
                .defaultHeader("Content-Type", "application/json")    // we'll always send JSON
                .build();
    }
}
```

**What's happening here step by step:**

1. `@Configuration` — tells Spring "this class creates beans (managed objects)." Spring scans for this at startup.
2. `@Value("${groq.api.key}")` — reads the value from `application.properties`. The actual key is NOT hardcoded in source. It reads `groq.api.key=gsk_abc123` from the config file.
3. `RestClient.builder()` — starts building a reusable HTTP client.
4. `.baseUrl("https://api.groq.com")` — every request will start with this URL. When you later call `.uri("/openai/v1/chat/completions")`, it becomes `https://api.groq.com/openai/v1/chat/completions`.
5. `.defaultHeader(...)` — these headers are automatically added to EVERY request made through this client. No need to repeat them in every call.
6. `@Bean` — registers this `RestClient` instance in Spring's container. Any other class that needs it can just declare `private final RestClient groqRestClient` and Spring injects it.

**Why a `@Bean` instead of just creating it with `new` in the service?**

If you wrote `new RestClient(...)` inside `AiSuggestionService`, every time Spring created that service it would create a new HTTP client. `RestClient` has connection pooling and other resources that should be shared and reused. By making it a `@Bean`, Spring creates it once at startup and shares the same instance everywhere — efficient.

---

### Step 2 — Model the request and response

The Groq API (and any OpenAI-compatible API) expects a specific JSON structure. You need Java classes that match that structure. Jackson (Spring's JSON library) will automatically convert your Java objects to/from JSON.

**`GroqMessage.java`** — one message in the conversation:

```java
@Data
@AllArgsConstructor
@NoArgsConstructor
public class GroqMessage {
    private String role;    // "system", "user", or "assistant"
    private String content; // the actual text
}
```

**`GroqRequest.java`** — the full request body:

```java
@Data
@Builder
public class GroqRequest {
    private String model;              // e.g. "llama-3.3-70b-versatile"
    private List<GroqMessage> messages;

    @JsonProperty("max_tokens")       // ← the JSON key is "max_tokens" but Java field is maxTokens
    private int maxTokens;

    private double temperature;
}
```

The `@JsonProperty("max_tokens")` annotation is important. Java convention is `camelCase` (maxTokens). The Groq API uses `snake_case` (max_tokens). Without the annotation, Jackson would send `maxTokens` in the JSON, which the API wouldn't understand.

**`GroqResponse.java`** — what comes back from the API:

```java
@Data
public class GroqResponse {

    private List<GroqChoice> choices;  // the API can return multiple alternatives, we take [0]
    private GroqUsage usage;           // token counts

    // convenience method — dig into choices[0].message.content
    public String getResponseText() {
        if (choices == null || choices.isEmpty()) return "";
        return choices.get(0).getMessage().getContent();
    }

    @Data
    public static class GroqChoice {
        private GroqMessage message;
    }

    @Data
    public static class GroqUsage {
        @JsonProperty("prompt_tokens")
        private int promptTokens;

        @JsonProperty("completion_tokens")
        private int completionTokens;
    }
}
```

The actual JSON that Groq sends back looks like this:

```json
{
  "choices": [
    {
      "message": {
        "role": "assistant",
        "content": "CARB TARGET: 45g — glucose is in safe range..."
      }
    }
  ],
  "usage": {
    "prompt_tokens": 312,
    "completion_tokens": 118
  }
}
```

Your `GroqResponse` class mirrors this structure exactly. Jackson reads the JSON keys and fills in the matching Java fields. The `@JsonProperty` annotations handle the snake_case/camelCase mismatch.

---

## Part 3 — Making the Actual AI Call

### The service method

Now the fun part. In `AiSuggestionService.java`, here is the core AI call stripped down to its essentials:

```java
@Service
@RequiredArgsConstructor
public class AiSuggestionService {

    private final RestClient groqRestClient;  // injected by Spring (our @Bean from GroqConfig)

    public String askAi(String systemPrompt, String userMessage) {

        GroqRequest request = GroqRequest.builder()
                .model("llama-3.3-70b-versatile")
                .maxTokens(500)
                .temperature(0.7)
                .messages(List.of(
                        new GroqMessage("system", systemPrompt),
                        new GroqMessage("user",   userMessage)
                ))
                .build();

        GroqResponse response = groqRestClient
                .post()                                      // HTTP POST
                .uri("/openai/v1/chat/completions")          // appended to baseUrl
                .body(request)                              // Jackson auto-serialises to JSON
                .retrieve()                                  // execute the request
                .body(GroqResponse.class);                  // Jackson auto-deserialises response

        return response.getResponseText();
    }
}
```

Read the `groqRestClient` chain like a sentence:
- **POST** to `/openai/v1/chat/completions`
- **with body** (serialise `request` to JSON automatically)
- **retrieve** the result
- **parse** the response body as `GroqResponse.class`

That's the entire HTTP call. 6 lines. Spring's `RestClient` handles:
- Opening the connection
- Writing the JSON
- Waiting for the response
- Reading the JSON
- Deserialising it into your Java class
- Closing the connection

---

## Part 4 — The Context Injection Pattern

Here is where our project gets interesting. Simply asking the AI "what should I eat?" gives generic advice. To get personalised advice, you need to tell the AI everything it needs to know — in the `user` message.

This is called **context injection**: you gather data from your database, format it as text, and inject it into the prompt.

Look at what `AiContextBuilder.java` produces for a user. The `userMessage` you send to the AI looks like this:

```
=== USER PROFILE ===
Name: Yash
Weight: 75 kg
Activity Level: MODERATELY_ACTIVE
Insulin-to-Carb Ratio: 1 unit covers 10g carbs
Target Glucose: 6 mmol/L

=== HYPO RISK SCORE ===
Score: 35/100 (MODERATE)
Factors driving the score: glucose trending down, recent rapid insulin
ACTION: Note the elevated risk when sizing carb recommendations.

=== LAST NIGHT ===
Wake-up glucose: 6.2 mmol/L
Night low: No
Night high: No

=== CURRENT GLUCOSE ===
Latest: 7.5 mmol/L (NORMAL) at 12:30 15-Apr
Context tag: PRE_MEAL
2-hour high: 7.5 mmol/L
2-hour low:  7.2 mmol/L

=== LAST INSULIN DOSE ===
Type: RAPID
Units: 4
Time: 10:00 15-Apr

=== FOOD PREFERENCES ===
THIS MEAL (LUNCH) — prioritise these:
  Preferred foods: chicken, rice, lentils
  Avoid: spicy food
  Cuisine: Indian

=== PERSONAL PATTERNS (last 30 days) ===
Night lows: 3 nights in 30 days
...
Recent trend: STABLE
7-day daytime average: 7.1 mmol/L

=== MEAL BEING PLANNED ===
Meal type: LUNCH
Food: dal and rice
Extra notes: planning to go for a run after

Give me carb target, protein target, a nutrition tip, exercise note if applicable, and any pattern alerts.
```

The AI has never "met" this user before. But by injecting all this context, the AI can give advice that considers:
- This person's specific glucose level right now
- Their hypo risk today
- What they ate last night and how they slept
- Their personal food preferences
- Their 30-day glucose patterns
- Their insulin history

This is not the AI "remembering" things. Every single call sends the full context fresh. The AI treats this text just like any document — it reads it, understands it, and responds based on it.

---

### How `AiContextBuilder` works

```java
@Component
@RequiredArgsConstructor
public class AiContextBuilder {

    private final GlucoseReadingRepository glucoseReadingRepository;
    private final InsulinDoseRepository insulinDoseRepository;
    // ... other repositories

    public String build(User user, ...) {
        StringBuilder ctx = new StringBuilder();

        appendUserProfile(ctx, user);      // static data from the User entity
        appendHypoRisk(ctx, hypoRisk);     // computed risk score (no DB call needed)
        appendLastNightSection(ctx, userId); // query NightLog table
        appendGlucoseSection(ctx, userId);  // query GlucoseReading table
        appendInsulinSection(ctx, userId);  // query InsulinDose table
        appendFoodPreferences(ctx, userId); // query UserFoodPreference table
        appendPatternSection(ctx, userId);  // query and aggregate 30 days of data

        return ctx.toString();
    }
}
```

Each `append*` method queries its own table and adds a formatted section to the `StringBuilder`. The result is one big string — the prompt. Notice that `AiContextBuilder` is a `@Component` (not a `@Service` or `@Repository`) — it's just a helper that builds strings, it doesn't hold business logic.

**Why `StringBuilder` instead of string concatenation?**

`String` in Java is immutable. `"hello" + " " + "world"` creates three String objects. If you're adding 20 sections with multiple lines each, you'd create hundreds of temporary Strings. `StringBuilder` builds everything in one mutable buffer — much faster and uses less memory.

---

## Part 5 — The System Prompt: Your Most Powerful Tool

The system message controls EVERYTHING about how the AI responds. Here is the pre-meal system prompt from our project, annotated:

```java
private static final String PRE_MEAL_PROMPT = """
        You are a certified nutritionist and fitness trainer specialising in Type 1 Diabetes (T1D).
        // ↑ Role definition. The AI adopts this persona for the entire response.

        The user is ABOUT TO EAT. Give practical, personalised pre-meal nutrition guidance.
        // ↑ Context framing. Tells the AI what situation it's in.

        STRICT RULES — never break these:
        1. NEVER suggest insulin doses, corrections, or adjustments. That is a medical decision for a doctor.
        // ↑ Legal/safety guardrails. Without this, the AI might suggest "take 4 units of insulin."
        //   In a medical app, that's dangerous. The system prompt is your enforcement mechanism.

        FORMAT your response exactly like this — no extra sections, no deviation:
        CARB TARGET: <amount>g — <one-line reason>
        PROTEIN TARGET: <amount>g — <one-line reason>
        NUTRITION TIP: <one practical tip>
        EXERCISE NOTE: <advice or "No exercise planned">
        PATTERN ALERT: <observation or "None noted">
        """;
        // ↑ Output format. CRITICAL for parsing. Without this, every response is different
        //   and you can't reliably extract values. With it, you can split by "CARB TARGET:",
        //   "PROTEIN TARGET:", etc.
```

**The three-part system prompt formula:**

1. **Role** — Who is the AI? ("You are a T1D nutritionist")
2. **Rules** — What must it never do? (safety guardrails)
3. **Format** — How must it structure its response?

The format section is the most underappreciated. When you control the format, you can parse the response in your frontend. In our `app.js`, the response text shows up exactly as CARB TARGET / PROTEIN TARGET / EXERCISE NOTE — because the system prompt demanded that format.

---

## Part 6 — Putting It All Together: One Request's Full Journey

Let's trace exactly what happens when a user clicks "Get AI Advice" in our app.

```
1. Browser (app.js)
   └── POST /ai-suggest
       body: { userId: 42, mealContext: "PRE_MEAL", mealType: "LUNCH",
               mealDescription: "dal and rice", notes: "going for a run after" }

2. AppController.java
   └── @PostMapping("/ai-suggest")
       └── calls aiSuggestionService.suggest(request)

3. AiSuggestionService.suggest()
   ├── Load User from DB (userRepository.findById)
   ├── Compute HypoRiskResult (hypoRiskService.calculate — queries glucose + insulin + nightlog)
   ├── Determine context: isPostMeal=false, isBedtime=false → use PRE_MEAL_PROMPT
   ├── Build user context string (aiContextBuilder.build — queries 5 different tables)
   ├── Build GroqRequest:
   │     messages: [
   │       { role: "system", content: PRE_MEAL_PROMPT },
   │       { role: "user",   content: <full context string from AiContextBuilder> }
   │     ]
   │     model: "llama-3.3-70b-versatile"
   │     maxTokens: 500, temperature: 0.7
   └── Call groqRestClient.post()...body(groqRequest)...body(GroqResponse.class)

4. HTTPS request leaves your server
   └── POST https://api.groq.com/openai/v1/chat/completions
       header: Authorization: Bearer gsk_...
       body: { "model": "llama-3.3-70b-versatile", "messages": [...], ... }

5. Groq's servers
   └── runs the Llama 3.3 70B model on your prompt
   └── generates a response

6. JSON response comes back to your server
   └── Jackson deserialises into GroqResponse
   └── AiSuggestionService extracts: advice text + token counts

7. AiSuggestResponseDto returned to AppController
   └── ResponseEntity.ok(dto) → JSON response to browser

8. Browser (app.js)
   └── displays advice text, hypo risk badge, exercise alert
```

The entire roundtrip from browser to Groq and back typically takes 1–4 seconds for a 500-token response. That's why we show a loading spinner ("⏳ Thinking...") while waiting.

---

## Part 7 — Common Patterns and Gotchas

### Pattern 1: `@JsonProperty` for snake_case fields

The AI APIs all use `snake_case` in their JSON (like `max_tokens`, `prompt_tokens`). Java convention is `camelCase`. You need `@JsonProperty` whenever they don't match:

```java
@JsonProperty("max_tokens")
private int maxTokens;

@JsonProperty("prompt_tokens")
private int promptTokens;
```

Forgetting this is one of the most common bugs when integrating with AI APIs. The request goes through but the API ignores the field (or returns an error).

---

### Pattern 2: Static final prompts

System prompts are defined as `private static final String`. Here's why each keyword matters:

```java
private static final String PRE_MEAL_PROMPT = "...";
// private  = only this class can see it
// static   = one copy shared across ALL instances of the service (not recreated per request)
// final    = can never be changed after the class loads
```

If it were just `private String`, Spring would create a new copy every time it injected the service. `static final` means one copy, created at class load time, shared forever — exactly right for a constant.

---

### Pattern 3: Null safety before token counting

The API should always return usage data, but defensive coding is smart:

```java
// Fragile:
int inputTokens = groqResponse.getUsage().getPromptTokens(); // NPE if usage is null

// Robust (what we do):
int inputTokens = groqResponse.getUsage() != null
        ? groqResponse.getUsage().getPromptTokens() : 0;
```

A null `usage` field shouldn't crash your whole app and lose the actual AI response.

---

### Pattern 4: Different contexts → different system prompts

We have three system prompts for three situations. Selecting the right one is a simple ternary:

```java
String systemPrompt = isBedtime  ? BEDTIME_PROMPT
                    : isPostMeal ? POST_MEAL_PROMPT
                    : PRE_MEAL_PROMPT;  // default
```

Chaining ternaries is fine for 2–3 options. For 5+, use a `Map<String, String>` or a `switch` expression instead.

---

### Pattern 5: Check for empty response

The AI could theoretically return an empty `choices` list (API error, safety filter triggered, etc.). Always check:

```java
public String getResponseText() {
    if (choices == null || choices.isEmpty()) return "";
    return choices.get(0).getMessage().getContent();
}
```

Calling `.get(0)` on an empty list throws `IndexOutOfBoundsException`. This guard is always worth adding.

---

## Part 8 — How the API Authentication Works

Every request to Groq includes this header:

```
Authorization: Bearer gsk_abc123yourapikey
```

This is **Bearer Token authentication**. The word "Bearer" is a standard HTTP auth scheme meaning "whoever bears (holds) this token is authorised." The AI provider gave you this token when you created an account — it's like your app's password for their service.

We set it in `GroqConfig`:
```java
.defaultHeader("Authorization", "Bearer " + apiKey)
```

The `defaultHeader` means it's automatically added to every request — you never need to remember to include it per call.

**The API key comes from `application.properties`:**
```properties
groq.api.key=gsk_your_actual_key_here
```

**Why not hardcode it in the Java file?**

1. If you push to GitHub, your key gets exposed — Groq will revoke it automatically (they scan public repos for leaked keys).
2. You might need different keys for dev vs production.
3. Other developers on the team shouldn't need your personal API key.

In production, this value comes from an environment variable, not a file.

---

## Part 9 — Choosing an AI Provider

When you're starting out you'll mainly choose between:

| Provider | Models | Pricing | Speed | Notes |
|---|---|---|---|---|
| **Groq** | Llama 3.3 70B, Mixtral | Free tier generous | Extremely fast (custom hardware) | What this project uses |
| **OpenAI** | GPT-4o, GPT-4o-mini | Paid | Fast | Most popular, best ecosystem |
| **Anthropic** | Claude 3.5 Sonnet | Paid | Fast | Very strong reasoning |
| **Google** | Gemini 2.0 | Free tier available | Fast | Multimodal (can handle images) |

**All of them use the same message format** if they support the OpenAI-compatible API. Groq explicitly advertises OpenAI compatibility — that's why our URL path is `/openai/v1/chat/completions` even though we're talking to Groq. If you wanted to switch to OpenAI tomorrow, you'd change:
1. The `baseUrl` in `GroqConfig`
2. The model name

That's it. No Java code changes needed.

---

## Part 10 — What We Built vs What's Possible

Here's what our project does and what the next steps would look like:

### What we built (stateless, single-turn)
```
User sends request → AI gets all context in one message → AI replies → done
```

Every call is independent. The AI doesn't "remember" your last conversation. We compensate by injecting fresh database data every time.

### What's next: multi-turn conversation
```
User: "What should I eat?"
AI: "Aim for 45g carbs..."
User: "What if I'm going to the gym in an hour?"
AI: "In that case, increase to 60g carbs and eat 30 minutes before..."
```

To do this, you save previous messages in your database and include them in the messages array:
```java
messages: [
    { role: "system", content: systemPrompt },
    { role: "user",   content: "What should I eat?" },
    { role: "assistant", content: "Aim for 45g carbs..." },  // ← saved previous reply
    { role: "user",   content: "What if I'm going to the gym?" }  // ← new question
]
```

### What's also possible (advanced)
- **Function calling / tool use** — the AI can call your Java functions. You tell the AI "you can call `getGlucoseReading()` and `logInsulin()`" and it will decide when to call them.
- **Streaming** — instead of waiting for the full response, stream tokens word by word (like ChatGPT's typing effect). Spring's `RestClient` supports SSE (Server-Sent Events) for this.
- **Vector databases + RAG** — store medical documents as embeddings, retrieve the relevant ones at query time, inject them into the context. This is how you give AI a "knowledge base."

---

## Summary — The 6 Files That Make It Work

| File | Role |
|---|---|
| `GroqConfig.java` | Creates a configured, authenticated `RestClient` bean — one per app |
| `GroqMessage.java` | Models one chat message: `{role, content}` |
| `GroqRequest.java` | Models the full API request body |
| `GroqResponse.java` | Models the API response; has `getResponseText()` helper |
| `AiContextBuilder.java` | Queries the DB and builds the "user" message — the context injection |
| `AiSuggestionService.java` | Orchestrates everything: pick prompt, build context, call API, return result |

---

## The Mental Model to Remember

```
System prompt  =  The AI's job description (you write this once, as a developer)
User message   =  Everything the AI needs to know right now (you build this from your DB)
Response       =  Text that follows the format you demanded in the system prompt

Tokens         =  The "atoms" of AI communication — costs money, watch your count
Temperature    =  0 = robot, 1 = human, 2 = chaos
RestClient     =  Spring's HTTP client — handles auth, serialisation, deserialisation
@JsonProperty  =  Bridge between Java camelCase and API snake_case
Context injection = Querying your DB + formatting as text + sending to AI = personalised advice
```

That's the complete picture. You now understand every line of AI code in this project.
