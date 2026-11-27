package com.example.ai

import com.example.data.PdfSummary
import com.example.pdf.PdfAiPayload
import com.google.firebase.Firebase
import com.google.firebase.ai.Chat
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeout

enum class SummaryStyle(val label: String, val promptInstruction: String) {
    EXECUTIVE(
        label = "Executive Brief",
        promptInstruction = "Produce a crisp executive summary highlighting core purpose, bottom-line conclusions, and critical decisions."
    ),
    DETAILED(
        label = "Detailed Breakdown",
        promptInstruction = "Provide a thorough breakdown covering main sections, supporting evidence, figures, and nuances."
    ),
    STUDY_NOTES(
        label = "Study Notes",
        promptInstruction = "Organize the summary like clear study notes focusing on definitions, core concepts, and memorable takeaways."
    )
}

class PdfAiRepository {

    private val summarySchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "A concise, accurate title for the summarized content"),
            "documentType" to Schema.string(description = "Short category like Research Paper, Contract, Manual, Report, Guide, or Article"),
            "tldr" to Schema.string(description = "A clear 2-3 sentence overview of the content"),
            "keyTakeaways" to Schema.array(
                items = Schema.string(),
                description = "4 to 6 key takeaways or main points"
            ),
            "actionItems" to Schema.array(
                items = Schema.string(),
                description = "Notable action items, deadlines, next steps, or caveats if present; empty array if none"
            ),
            "keyTopics" to Schema.array(
                items = Schema.string(),
                description = "3 to 5 short topic tags"
            )
        )
    )

    private val summaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = summarySchema
            }
        )
    }

    private val chatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            systemInstruction = content {
                text(
                    "You are Folio, a helpful and precise PDF reading assistant. " +
                        "Answer user questions directly based on the attached PDF document. " +
                        "Reference page numbers or section headings when helpful, stay concise and clear, " +
                        "and honestly state if a detail is not present in the document."
                )
            }
        )
    }

    fun warmUp() {
        runCatching {
            summaryModel
            chatModel
        }
    }

    suspend fun summarize(
        documentName: String,
        payload: PdfAiPayload,
        style: SummaryStyle
    ): PdfSummary {
        val scopeLabel = when (payload) {
            is PdfAiPayload.PdfBytes -> payload.scopeNote
            is PdfAiPayload.PageBitmaps -> payload.scopeNote
        }

        val prompt = buildString {
            appendLine("Summarize the attached PDF content from \"$documentName\" ($scopeLabel).")
            appendLine(style.promptInstruction)
            appendLine("Keep takeaways concrete, accurate, and grounded strictly in the provided document.")
        }

        val inputContent = content {
            text(prompt)
            when (payload) {
                is PdfAiPayload.PdfBytes -> {
                    inlineData(payload.bytes, "application/pdf")
                }
                is PdfAiPayload.PageBitmaps -> {
                    payload.pages.forEach { (pageIdx, bitmap) ->
                        text("Page ${pageIdx + 1}:")
                        image(bitmap)
                    }
                }
            }
        }

        val response = withTimeout(60_000L) {
            summaryModel.generateContent(inputContent)
        }
        val jsonText = response.text
        if (jsonText.isNullOrBlank()) {
            throw IllegalStateException("Unable to generate a summary.")
        }
        return PdfSummary.fromJsonString(jsonText, fallbackScope = scopeLabel)
    }

    fun startDocumentChat(
        documentName: String,
        payload: PdfAiPayload
    ): Chat {
        val contextContent = content("user") {
            text("Here is the PDF document \"$documentName\" for our Q&A session. Please ground all your answers in this content.")
            when (payload) {
                is PdfAiPayload.PdfBytes -> {
                    inlineData(payload.bytes, "application/pdf")
                }
                is PdfAiPayload.PageBitmaps -> {
                    payload.pages.forEach { (pageIdx, bitmap) ->
                        text("Page ${pageIdx + 1}:")
                        image(bitmap)
                    }
                }
            }
        }
        val ackContent = content("model") {
            text("I have reviewed \"$documentName\" and am ready to answer your questions.")
        }
        return chatModel.startChat(history = listOf(contextContent, ackContent))
    }

    fun sendMessageStream(chat: Chat, userMessage: String): Flow<String> {
        return chat.sendMessageStream(userMessage).map { chunk ->
            chunk.text.orEmpty()
        }
    }

    companion object {
        fun isCancellation(t: Throwable): Boolean = t is CancellationException
    }
}
