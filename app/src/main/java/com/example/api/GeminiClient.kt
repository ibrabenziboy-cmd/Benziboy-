package com.example.api

import android.util.Log
import com.example.BuildConfig
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class GenerateContentRequest(
    @Json(name = "contents") val contents: List<Content>,
    @Json(name = "generationConfig") val generationConfig: GenerationConfig? = null,
    @Json(name = "systemInstruction") val systemInstruction: Content? = null
)

@JsonClass(generateAdapter = true)
data class Content(
    @Json(name = "parts") val parts: List<Part>
)

@JsonClass(generateAdapter = true)
data class Part(
    @Json(name = "text") val text: String? = null
)

@JsonClass(generateAdapter = true)
data class GenerationConfig(
    @Json(name = "responseMimeType") val responseMimeType: String? = null,
    @Json(name = "temperature") val temperature: Float? = null
)

@JsonClass(generateAdapter = true)
data class GenerateContentResponse(
    @Json(name = "candidates") val candidates: List<Candidate>?
)

@JsonClass(generateAdapter = true)
data class Candidate(
    @Json(name = "content") val content: Content?
)

@JsonClass(generateAdapter = true)
data class CommandResult(
    @Json(name = "action") val action: String, // "ADD", "CALL", "DELETE", "UNKNOWN"
    @Json(name = "contactName") val contactName: String? = null,
    @Json(name = "phoneNumber") val phoneNumber: String? = null,
    @Json(name = "feedbackMessage") val feedbackMessage: String
)

interface GeminiApiService {
    @POST("v1beta/models/gemini-3.5-flash:generateContent")
    suspend fun generateContent(
        @Query("key") apiKey: String,
        @Body request: GenerateContentRequest
    ): GenerateContentResponse
}

object RetrofitClient {
    private const val BASE_URL = "https://generativelanguage.googleapis.com/"

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    // Setup Moshi with Kotlin reflection support
    val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    val service: GeminiApiService by lazy {
        val retrofit = Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
        retrofit.create(GeminiApiService::class.java)
    }
}

object CommandCommander {
    private const val TAG = "CommandCommander"

    private val systemPrompt = """
        You are a smart voice and text dialer assistant for Android.
        Parse the user's spoken or written command and return a structured JSON object representing their intent.
        
        The JSON object must contain EXACTLY the following fields:
        1. "action": A String which MUST be one of:
           - "ADD" : To register, add, save, or keep a contact phone number.
           - "CALL" : To place an automatic call, dial, ring, or phone a registered contact or raw number.
           - "DELETE" : To delete, remove, erase, or unregister a contact's number.
           - "UNKNOWN" : For any check-in, chat, or unrecognized speech commands.
        2. "contactName": A String representing the parsed contact's name (null if not found/unspecified). Always capitalize the first letter of each word.
        3. "phoneNumber": A String representing the corresponding phone number (null if not found/unspecified). Should only contain phone digits and allowed calling marks (+, -, spaces, parentheses).
        4. "feedbackMessage": A friendly String describing what you understood and what action you are starting (e.g., "Adding David with number +123456" or "Auto-calling David").

        Examples:
        - "add contact David with number 071234567" -> {"action": "ADD", "contactName": "David", "phoneNumber": "071234567", "feedbackMessage": "I have registered David with number 071234567."}
        - "call David now" -> {"action": "CALL", "contactName": "David", "phoneNumber": null, "feedbackMessage": "Auto-calling David."}
        - "dial number +1 555-555" -> {"action": "CALL", "contactName": null, "phoneNumber": "+1 555-555", "feedbackMessage": "Calling +1 555-555."}
        - "delete Sarah please" -> {"action": "DELETE", "contactName": "Sarah", "phoneNumber": null, "feedbackMessage": "Removing Sarah from your speed dial contacts."}
        - "what is the weather today?" -> {"action": "UNKNOWN", "contactName": null, "phoneNumber": null, "feedbackMessage": "I can only add contacts, delete them, or place auto-calls. Try saying: 'Add Sarah 012345', 'Call Sarah', or 'Delete Sarah'."}

        Return ONLY the raw JSON block without markdown enclosing tag or comments.
    """.trimIndent()

    /**
     * Tries to use Gemini API to parse the command string.
     * If unconfigured, offline, or returns error, falls back to local regex matching.
     */
    suspend fun parseCommand(command: String): Pair<CommandResult, Boolean> = withContext(Dispatchers.IO) {
        val apiKey = BuildConfig.GEMINI_API_KEY
        val hasApiKey = apiKey.isNotEmpty() && apiKey != "MY_GEMINI_API_KEY"

        if (!hasApiKey) {
            Log.w(TAG, "Gemini API key is unconfigured, falling back to local processing.")
            return@withContext Pair(parseOfflineCommand(command), false) // false means offline fallback used
        }

        try {
            val request = GenerateContentRequest(
                contents = listOf(Content(parts = listOf(Part(text = command)))),
                generationConfig = GenerationConfig(
                    responseMimeType = "application/json",
                    temperature = 0.1f
                ),
                systemInstruction = Content(parts = listOf(Part(text = systemPrompt)))
            )

            val response = RetrofitClient.service.generateContent(apiKey, request)
            val jsonText = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text

            if (jsonText != null) {
                val cleanedJson = jsonText.trim()
                    .replace("```json", "")
                    .replace("```", "")
                    .trim()
                val parsed = RetrofitClient.moshi.adapter(CommandResult::class.java).fromJson(cleanedJson)
                if (parsed != null) {
                    return@withContext Pair(parsed, true) // true means parsed via AI
                }
            }
            // If parsed returned empty, fallback
            Pair(parseOfflineCommand(command), false)
        } catch (e: Exception) {
            Log.e(TAG, "Gemini API call failed, falling back to offline parser", e)
            Pair(parseOfflineCommand(command), false)
        }
    }

    /**
     * Highly optimized, robust local command parser as synchronous fast offline fallback.
     */
    fun parseOfflineCommand(input: String): CommandResult {
        val trimmed = input.trim()
        val lower = trimmed.lowercase()

        // 1. Check for CALL / DIAL commands
        if (lower.startsWith("call") || lower.startsWith("dial") || lower.startsWith("phone") || lower.startsWith("ring")) {
            val startIdx = if (lower.startsWith("phone")) 5 else if (lower.startsWith("ring")) 4 else 4
            val content = trimmed.substring(startIdx).trim()
            if (content.isEmpty()) {
                return CommandResult(
                    action = "UNKNOWN",
                    feedbackMessage = "Who would you like to call? Try saying: 'Call David' or 'Call +1 (555) 123-4567'"
                )
            }
            // Check if contents are digits/marks or name
            val isDigitsOnly = content.all { it.isDigit() || it == '+' || it == '-' || it == ' ' || it == '(' || it == ')' }
            return if (isDigitsOnly && content.any { it.isDigit() }) {
                CommandResult(
                    action = "CALL",
                    phoneNumber = content,
                    feedbackMessage = "Placing automatic call to number: $content"
                )
            } else {
                val formattedName = content.split(" ").joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
                CommandResult(
                    action = "CALL",
                    contactName = formattedName,
                    feedbackMessage = "Locating and calling $formattedName..."
                )
            }
        }

        // 2. Check for DELETE / REMOVE commands
        if (lower.startsWith("delete") || lower.startsWith("remove") || lower.startsWith("erase")) {
            val startIdx = if (lower.startsWith("delete")) 6 else if (lower.startsWith("remove")) 6 else 5
            val content = trimmed.substring(startIdx).trim()
            if (content.isEmpty()) {
                return CommandResult(
                    action = "UNKNOWN",
                    feedbackMessage = "Who should be deleted? Try saying: 'Delete Sarah'."
                )
            }
            val formattedName = content.split(" ").joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
            return CommandResult(
                action = "DELETE",
                contactName = formattedName,
                feedbackMessage = "Looking up $formattedName to delete from contacts."
            )
        }

        // 3. Check for ADD / REGISTER / SAVE commands
        if (lower.startsWith("add") || lower.startsWith("register") || lower.startsWith("save") || lower.startsWith("create")) {
            val startIdx = when {
                lower.startsWith("register") -> 8
                lower.startsWith("create") -> 6
                lower.startsWith("save") -> 4
                else -> 3
            }
            var text = trimmed.substring(startIdx).trim()
            if (text.lowercase().startsWith("contact")) {
                text = text.substring(7).trim()
            }

            // Look for a phone number inside the command
            val words = text.split(Regex("\\s+"))
            if (words.size >= 2) {
                // If the last word is mostly digits/valid phone symbols, take it as the number
                val lastWord = words.last()
                val isNumber = lastWord.length >= 3 && lastWord.any { it.isDigit() } && lastWord.all { it.isDigit() || it == '+' || it == '-' }
                if (isNumber) {
                    val name = words.dropLast(1).joinToString(" ").split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
                    return CommandResult(
                        action = "ADD",
                        contactName = name,
                        phoneNumber = lastWord,
                        feedbackMessage = "Registered $name with phone number $lastWord locally."
                    )
                }
            }

            // General Regex for extracting numeric combinations (or + prefixed combinations)
            val numberRegex = Regex("(\\+?\\d[\\d\\s\\-]{3,15})")
            val match = numberRegex.find(text)
            if (match != null) {
                val phoneNumber = match.value.trim()
                val remaining = text.replace(phoneNumber, "")
                    .replace(Regex("(?i)\\b(with|number|at|phone|mobile)\\b"), "")
                    .trim()
                val name = remaining.split(" ").filter { it.isNotBlank() }.joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
                if (name.isNotEmpty()) {
                    return CommandResult(
                        action = "ADD",
                        contactName = name,
                        phoneNumber = phoneNumber,
                        feedbackMessage = "Registered $name with phone number $phoneNumber locally."
                    )
                }
            }
        }

        // Fallback info explanation
        return CommandResult(
            action = "UNKNOWN",
            feedbackMessage = "Command input not recognized. Try saying: 'Add Sarah 0712345678', 'Call Sarah', or 'Delete Sarah'."
        )
    }
}
