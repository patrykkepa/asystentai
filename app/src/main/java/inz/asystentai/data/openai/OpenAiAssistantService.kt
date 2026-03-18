package inz.asystentai.data.openai

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

class OpenAiAssistantService(
    private val apiKey: String,
    private val baseUrl: String = "https://api.openai.com/v1/chat/completions",
    private val model: String = "gpt-4o-mini",
) {
    private val client = OkHttpClient()

    fun analyzeImageBase64(
        base64Image: String,
        selectedMode: String,
        searchTerm: String?,
        onResult: (String) -> Unit
    ) {
        val agentDescription = "You are an assistant of a visually impaired person. Respond in Polish."

        val textContent = when (selectedMode) {
            "zwięzły" -> "Przeanalizuj zdjęcie i sklasyfikuj: bezpiecznie, ryzykownie, niebezpiecznie. Pierwsze słowo to klasyfikacja."
            "szczegółowy" -> "Przeanalizuj zdjęcie i sklasyfikuj: bezpiecznie, ryzykownie, niebezpiecznie. Pierwsze słowo to klasyfikacja. Uzasadnij decyzję w punktach. Pomiń oświetlenie, zwróć uwagę na przedmioty będące na prost zdjęcia które mogą przeszkadzać w przemieszczeniu się."
            "opisowy" -> "Sklasyfikuj zdjęcie i dokładnie opisz, co widać."
            "szukaj" -> if (searchTerm != null)
                "Sprawdź, czy na zdjęciu jest obiekt: $searchTerm."
            else "Opisz co widzisz."
            else -> "Opisz, co widzisz."
        }

        val userContentArray = JSONArray().apply {
            put(JSONObject().apply { put("type", "text"); put("text", textContent) })
            put(JSONObject().apply {
                put("type", "image_url")
                put("image_url", JSONObject().apply {
                    put("url", "data:image/jpeg;base64,$base64Image")
                })
            })
        }

        val messagesArray = JSONArray().apply {
            put(JSONObject().apply { put("role", "system"); put("content", agentDescription) })
            put(JSONObject().apply { put("role", "user"); put("content", userContentArray) })
        }

        val requestBodyJson = JSONObject().apply {
            put("model", model)
            put("messages", messagesArray)
            put("max_tokens", 300)
        }

        val requestBody = RequestBody.create(
            "application/json".toMediaTypeOrNull(),
            requestBodyJson.toString()
        )

        val request = Request.Builder()
            .url(baseUrl)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(requestBody)
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                onResult("Request failed: ${e.message}")
            }

            override fun onResponse(call: Call, response: Response) {
                if (!response.isSuccessful) {
                    onResult("API error: ${response.code}")
                    return
                }

                val responseBody = response.body?.string()
                try {
                    val content = JSONObject(responseBody ?: "")
                        .getJSONArray("choices")
                        .getJSONObject(0)
                        .getJSONObject("message")
                        .getString("content")
                    onResult(content)
                } catch (e: Exception) {
                    onResult("Parse error: ${e.message}")
                }
            }
        })
    }
}