
package com.openjarvis.local

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.StatFs
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingMode
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

const val GEMMA4_E4B_SIZE_BYTES = 3_659_530_240L

private const val TAG = "Gemma4LocalChat"
private const val MAX_CONTEXT_TOKENS = 4096
private const val MAX_OUTPUT_TOKENS = 256
private const val MAX_CONTEXT_TEXT_CHARS = 3000
private const val MAX_PERSISTED_MESSAGES = 200
private const val CHAT_HISTORY_PREFS = "jarvis_local_chat_history"
private const val CHAT_HISTORY_KEY = "messages"
private const val MODEL_REVISION = "28299f30ee4d43294517a4ac93abd6163412f07f"
private const val GEMMA4_E4B_SHA256 =
    "0b2a8980ce155fd97673d8e820b4d29d9c7d99b8fa6806f425d969b145bd52e0"
private const val MODEL_DOWNLOAD_URL =
    "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/" +
        "$MODEL_REVISION/gemma-4-E4B-it.litertlm?download=true"

enum class GemmaBackendPreference {
    GPU_FIRST,
    CPU_ONLY,
}

data class GemmaChatMessage(
    val isUser: Boolean,
    val text: String,
)

data class GemmaRuntimeMetrics(
    val backend: String,
    val mtpEnabled: Boolean,
    val initializationMillis: Long,
    val appPssMegabytes: Long,
    val availableRamMegabytes: Long,
    val thermalStatus: String,
    val charactersPerSecond: Double? = null,
)

sealed interface GemmaModelStatus {
    data object Checking : GemmaModelStatus
    data object Missing : GemmaModelStatus
    data class Paused(val downloadedBytes: Long) : GemmaModelStatus
    data class Downloading(val downloadedBytes: Long) : GemmaModelStatus
    data object Ready : GemmaModelStatus
    data class Loading(val backend: String) : GemmaModelStatus
    data class Loaded(val metrics: GemmaRuntimeMetrics) : GemmaModelStatus
    data class Failed(
        val message: String,
        val downloadedBytes: Long,
        val modelInstalled: Boolean = false,
    ) : GemmaModelStatus
}

data class GemmaChatUiState(
    val modelStatus: GemmaModelStatus = GemmaModelStatus.Checking,
    val messages: List<GemmaChatMessage> = emptyList(),
    val isGenerating: Boolean = false,
    val error: String? = null,
    val backendPreference: GemmaBackendPreference = GemmaBackendPreference.GPU_FIRST,
)

class Gemma4LocalChatController(context: Context) : AutoCloseable {
    private val appContext = context.applicationContext
    private val rootJob = SupervisorJob()
    private val scope = CoroutineScope(rootJob + Dispatchers.IO)
    private val runtimeMutex = Mutex()
    private val closed = AtomicBoolean(false)
    private val mutableUiState = MutableStateFlow(GemmaChatUiState())
    private val historyPreferences = appContext.getSharedPreferences(
        CHAT_HISTORY_PREFS,
        Context.MODE_PRIVATE,
    )
    private val modelFile = File(
        File(appContext.filesDir, "models"),
        "gemma-4-E4B-it.litertlm",
    )
    private val downloader = PinnedModelDownloader(
        downloadUrl = MODEL_DOWNLOAD_URL,
        modelFile = modelFile,
        expectedBytes = GEMMA4_E4B_SIZE_BYTES,
        expectedSha256 = GEMMA4_E4B_SHA256,
        availableBytes = {
            StatFs(appContext.filesDir.absolutePath).availableBytes
        },
    )

    val uiState: StateFlow<GemmaChatUiState> = mutableUiState.asStateFlow()

    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var engineLoadJob: Job? = null
    private var downloadJob: Job? = null
    private var backendSwitchJob: Job? = null
    private var generationJob: Job? = null
    private var runtimeMetrics: GemmaRuntimeMetrics? = null

    init {
        scope.launch {
            restoreChatHistory()
            refreshModelStatus()
        }
    }

    fun startDownload() {
        if (
            closed.get() ||
            downloadJob?.isActive == true ||
            engineLoadJob?.isActive == true ||
            backendSwitchJob?.isActive == true ||
            generationJob?.isActive == true
        ) {
            return
        }

        downloadJob = scope.launch {
            var modelInstalled = false
            try {
                if (downloader.isInstalledModelValid()) {
                    modelInstalled = true
                    mutableUiState.update { it.copy(modelStatus = GemmaModelStatus.Ready) }
                } else {
                    downloader.discardInvalidInstalledFile()
                    mutableUiState.update {
                        it.copy(
                            modelStatus = GemmaModelStatus.Downloading(
                                downloader.partialFile.length()
                            ),
                            error = null,
                        )
                    }
                    downloader.download { downloadedBytes ->
                        mutableUiState.update {
                            it.copy(modelStatus = GemmaModelStatus.Downloading(downloadedBytes))
                        }
                    }
                    mutableUiState.update { it.copy(modelStatus = GemmaModelStatus.Ready) }
                    modelInstalled = true
                }
                initializeEngine()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: PinnedModelDownloader.InsufficientModelStorageException) {
                mutableUiState.update {
                    it.copy(
                        modelStatus = GemmaModelStatus.Failed(
                            "저장 공간이 부족합니다. 내부 저장 공간을 확보한 뒤 다시 시도해 주세요.",
                            downloader.partialFile.length(),
                        )
                    )
                }
            } catch (error: PinnedModelDownloader.ModelIntegrityException) {
                Log.e(TAG, "Downloaded Gemma 4 E4B model failed integrity verification.", error)
                mutableUiState.update {
                    it.copy(
                        modelStatus = GemmaModelStatus.Failed(
                            "모델 파일 무결성 검증에 실패했습니다. 다시 다운로드해 주세요.",
                            downloader.partialFile.length(),
                        )
                    )
                }
            } catch (error: OutOfMemoryError) {
                mutableUiState.update {
                    it.copy(
                        modelStatus = GemmaModelStatus.Failed(
                            "메모리가 부족해 모델을 불러오지 못했습니다. 다른 앱을 종료한 뒤 다시 시도해 주세요.",
                            downloader.partialFile.length(),
                            modelInstalled,
                        )
                    )
                }
                Log.e(TAG, "Insufficient memory while loading Gemma 4 E4B.", error)
            } catch (error: Exception) {
                Log.e(TAG, "Could not download or load Gemma 4 E4B.", error)
                mutableUiState.update {
                    it.copy(
                        modelStatus = GemmaModelStatus.Failed(
                            "다운로드 또는 모델 로드에 실패했습니다. 네트워크를 확인하고 다시 시도해 주세요.",
                            downloader.partialFile.length(),
                            modelInstalled,
                        )
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        val job = downloadJob ?: return
        scope.launch {
            val wasActive = job.isActive
            job.cancelAndJoin()
            if (wasActive) {
                releaseRuntime()
            }
            refreshModelStatus()
        }
    }

    fun loadModel() {
        if (
            closed.get() ||
            downloadJob?.isActive == true ||
            generationJob?.isActive == true ||
            backendSwitchJob?.isActive == true ||
            engineLoadJob?.isActive == true
        ) {
            return
        }

        engineLoadJob = scope.launch {
            try {
                initializeEngine()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: OutOfMemoryError) {
                releaseRuntime()
                mutableUiState.update {
                    it.copy(
                        modelStatus = GemmaModelStatus.Failed(
                            "메모리가 부족해 모델을 불러오지 못했습니다. 다른 앱을 종료한 뒤 다시 시도해 주세요.",
                            0,
                            true,
                        )
                    )
                }
                Log.e(TAG, "Insufficient memory while loading Gemma 4 E4B.", error)
            } catch (error: Exception) {
                Log.e(TAG, "Could not load Gemma 4 E4B.", error)
                mutableUiState.update {
                    it.copy(
                        modelStatus = GemmaModelStatus.Failed(
                            "모델을 불러오지 못했습니다. 다시 시도해 주세요.",
                            0,
                            true,
                        )
                    )
                }
            }
        }
    }

    fun toggleBackendPreference() {
        if (
            closed.get() ||
            generationJob?.isActive == true ||
            downloadJob?.isActive == true ||
            engineLoadJob?.isActive == true ||
            backendSwitchJob?.isActive == true
        ) {
            return
        }

        val nextPreference = when (mutableUiState.value.backendPreference) {
            GemmaBackendPreference.GPU_FIRST -> GemmaBackendPreference.CPU_ONLY
            GemmaBackendPreference.CPU_ONLY -> GemmaBackendPreference.GPU_FIRST
        }

        backendSwitchJob = scope.launch {
            try {
                releaseRuntime()
                mutableUiState.update {
                    it.copy(backendPreference = nextPreference, error = null)
                }
                initializeEngine()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: OutOfMemoryError) {
                releaseRuntime()
                mutableUiState.update {
                    it.copy(
                        modelStatus = GemmaModelStatus.Failed(
                            "메모리가 부족해 모델을 불러오지 못했습니다.",
                            0,
                            true,
                        )
                    )
                }
                Log.e(TAG, "Insufficient memory while changing backend.", error)
            } catch (error: Exception) {
                Log.e(TAG, "Could not initialize the selected backend.", error)
                mutableUiState.update {
                    it.copy(
                        modelStatus = GemmaModelStatus.Failed(
                            "선택한 실행 엔진을 사용할 수 없습니다. 다른 엔진을 선택해 주세요.",
                            0,
                            true,
                        )
                    )
                }
            }
        }
    }

    fun sendMessage(text: String): Boolean {
        val prompt = text.trim()
        if (closed.get() || prompt.isEmpty() || generationJob?.isActive == true) return false
        if (!isModelUsable(mutableUiState.value.modelStatus)) return false
        if (prompt.length > MAX_CONTEXT_TEXT_CHARS) {
            mutableUiState.update {
                it.copy(error = "한 번에 입력할 수 있는 길이는 3,000자입니다.")
            }
            return false
        }

        val history = mutableUiState.value.messages
        val boundedHistory = boundedHistory(history, prompt.length)
        val responseIndex = history.size + 1
        mutableUiState.update {
            it.copy(
                messages = it.messages + listOf(
                    GemmaChatMessage(isUser = true, text = prompt),
                    GemmaChatMessage(isUser = false, text = ""),
                ),
                isGenerating = true,
                error = null,
            )
        }
        generationJob = scope.launch {
            var inferenceStartedAt = 0L
            var responseCharacters = 0
            persistChatHistory()
            try {
                initializeEngine()
                val activeConversation = createConversation(boundedHistory)
                inferenceStartedAt = System.nanoTime()
                activeConversation
                    .sendMessageAsync(prompt, maxOutputToken = MAX_OUTPUT_TOKENS)
                    .collect { message ->
                        val textChunk = message.toString()
                        if (textChunk.isNotEmpty()) {
                            responseCharacters += textChunk.length
                            mutableUiState.update { current ->
                                val messages = current.messages.toMutableList()
                                val previous = messages[responseIndex]
                                messages[responseIndex] = previous.copy(
                                    text = previous.text + textChunk
                                )
                                current.copy(messages = messages)
                            }
                        }
                    }
                val elapsedSeconds =
                    (System.nanoTime() - inferenceStartedAt) / 1_000_000_000.0
                runtimeMetrics?.let { metrics ->
                    val updatedMetrics = captureMetrics(
                        backend = metrics.backend,
                        mtpEnabled = metrics.mtpEnabled,
                        initializationMillis = metrics.initializationMillis,
                    ).copy(
                        charactersPerSecond = if (elapsedSeconds > 0) {
                            responseCharacters / elapsedSeconds
                        } else {
                            null
                        },
                    )
                    runtimeMetrics = updatedMetrics
                    mutableUiState.update {
                        it.copy(modelStatus = GemmaModelStatus.Loaded(updatedMetrics))
                    }
                }
            } catch (cancelled: CancellationException) {
                if (!currentCoroutineContext().isActive) {
                    setEmptyResponseText(responseIndex, "응답이 중단되었습니다.")
                    throw cancelled
                }
                setEmptyResponseText(responseIndex, "응답이 중단되었습니다.")
            } catch (error: OutOfMemoryError) {
                Log.e(TAG, "Inference ran out of memory.", error)
                releaseRuntime()
                mutableUiState.update {
                    it.copy(
                        error = "메모리가 부족해 응답을 중단했습니다. 앱을 닫고 다시 시도해 주세요.",
                        modelStatus = GemmaModelStatus.Ready,
                    )
                }
            } catch (error: LinkageError) {
                Log.e(TAG, "LiteRT-LM native inference failed to link.", error)
                mutableUiState.update {
                    it.copy(error = "LiteRT-LM 실행 엔진을 사용할 수 없습니다.")
                }
            } catch (error: Exception) {
                Log.e(TAG, "Gemma inference failed.", error)
                setEmptyResponseText(responseIndex, "응답 생성에 실패했습니다.")
                mutableUiState.update {
                    val failedStatus = if (it.modelStatus is GemmaModelStatus.Loading) {
                        GemmaModelStatus.Failed(
                            "모델을 불러오지 못했습니다. 다시 시도해 주세요.",
                            0,
                            true,
                        )
                    } else {
                        it.modelStatus
                    }
                    it.copy(
                        error = "Gemma 응답 생성에 실패했습니다. 다시 시도해 주세요.",
                        modelStatus = failedStatus,
                    )
                }
            } finally {
                mutableUiState.update { it.copy(isGenerating = false) }
                persistChatHistory()
            }
        }
        return true
    }

    fun cancelResponse() {
        val job = generationJob ?: return
        scope.launch {
            try {
                conversation?.cancelProcess()
            } catch (error: Exception) {
                Log.e(TAG, "Could not cancel the active Gemma inference.", error)
                mutableUiState.update {
                    it.copy(error = "응답 중단에 실패했습니다. 모델 리소스를 정리합니다.")
                }
            } catch (error: LinkageError) {
                Log.e(TAG, "Native inference cancellation failed to link.", error)
                mutableUiState.update {
                    it.copy(error = "응답 중단 기능을 사용할 수 없습니다.")
                }
            } finally {
                job.cancelAndJoin()
            }
        }
    }

    fun onAppBackgrounded() {
        if (closed.get()) return

        scope.launch {
            downloadJob?.cancelAndJoin()
            engineLoadJob?.cancelAndJoin()
            backendSwitchJob?.cancelAndJoin()

            generationJob?.let { job ->
                try {
                    conversation?.cancelProcess()
                } catch (error: Exception) {
                    Log.e(TAG, "Could not stop inference while backgrounding.", error)
                } catch (error: LinkageError) {
                    Log.e(TAG, "Native cancellation failed while backgrounding.", error)
                }

                job.cancelAndJoin()
            }

            releaseRuntime()
            refreshModelStatus()
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return

        scope.launch {
            downloadJob?.cancelAndJoin()
            engineLoadJob?.cancelAndJoin()
            backendSwitchJob?.cancelAndJoin()

            generationJob?.let { job ->
                try {
                    conversation?.cancelProcess()
                } catch (error: Exception) {
                    Log.e(TAG, "Could not stop inference while closing.", error)
                } catch (error: LinkageError) {
                    Log.e(TAG, "Native inference cancellation failed while closing.", error)
                }

                job.cancelAndJoin()
            }

            releaseRuntime()
            rootJob.cancel()
        }
    }

    private suspend fun refreshModelStatus() {
        val modelValid = withContext(Dispatchers.IO) {
            downloader.isInstalledModelValid()
        }
        if (modelValid) {
            mutableUiState.update { it.copy(modelStatus = GemmaModelStatus.Ready) }
            return
        }
        try {
            downloader.discardInvalidInstalledFile()
        } catch (error: Exception) {
            Log.e(TAG, "Could not remove an invalid Gemma model file.", error)
            mutableUiState.update {
                it.copy(
                    modelStatus = GemmaModelStatus.Failed(
                        "손상된 모델 파일을 제거할 수 없습니다. 저장 공간을 확인해 주세요.",
                        downloader.partialFile.length(),
                    )
                )
            }
            return
        }
        val downloadedBytes = downloader.partialFile.length()
        mutableUiState.update {
            it.copy(
                modelStatus = if (downloadedBytes > 0L) {
                    GemmaModelStatus.Paused(downloadedBytes)
                } else {
                    GemmaModelStatus.Missing
                }
            )
        }
    }

    private suspend fun initializeEngine() {
        runtimeMutex.withLock {
            engine?.let {
                runtimeMetrics?.let { metrics ->
                    mutableUiState.update { state ->
                        state.copy(modelStatus = GemmaModelStatus.Loaded(metrics))
                    }
                }
                return@withLock
            }

            if (!downloader.isInstalledModelValid()) {
                throw IllegalStateException("Gemma 4 E4B has not been downloaded.")
            }

            val attempts = when (mutableUiState.value.backendPreference) {
                GemmaBackendPreference.GPU_FIRST -> listOf(
                    EngineAttempt(Backend.GPU(), mtpEnabled = true),
                    EngineAttempt(Backend.GPU(), mtpEnabled = false),
                    EngineAttempt(Backend.CPU(), mtpEnabled = true),
                    EngineAttempt(Backend.CPU(), mtpEnabled = false),
                )
                GemmaBackendPreference.CPU_ONLY -> listOf(
                    EngineAttempt(Backend.CPU(), mtpEnabled = true),
                    EngineAttempt(Backend.CPU(), mtpEnabled = false),
                )
            }
            var lastError: Exception? = null
            for (attempt in attempts) {
                mutableUiState.update {
                    it.copy(modelStatus = GemmaModelStatus.Loading(attempt.backend.name))
                }
                val startedAt = System.nanoTime()
                var candidate: Engine? = null
                try {
                    val initializedCandidate = Engine(
                        EngineConfig(
                            modelPath = modelFile.absolutePath,
                            backend = attempt.backend,
                            maxNumTokens = MAX_CONTEXT_TOKENS,
                            cacheDir = appContext.cacheDir.absolutePath,
                            speculativeDecodingConfig = SpeculativeDecodingConfig(
                                mode = if (attempt.mtpEnabled) {
                                    SpeculativeDecodingMode.ON
                                } else {
                                    SpeculativeDecodingMode.OFF
                                }
                            ),
                        )
                    )
                    candidate = initializedCandidate
                    initializedCandidate.initialize()
                    val metrics = captureMetrics(
                        backend = attempt.backend.name,
                        mtpEnabled = attempt.mtpEnabled,
                        initializationMillis = TimeUnit.NANOSECONDS.toMillis(
                            System.nanoTime() - startedAt
                        ),
                    )
                    engine = initializedCandidate
                    runtimeMetrics = metrics
                    mutableUiState.update {
                        it.copy(modelStatus = GemmaModelStatus.Loaded(metrics))
                    }
                    return@withLock
                } catch (cancelled: CancellationException) {
                    candidate?.let(::closeCandidate)
                    throw cancelled
                } catch (error: OutOfMemoryError) {
                    candidate?.let(::closeCandidate)
                    throw error
                } catch (error: LinkageError) {
                    candidate?.let(::closeCandidate)
                    Log.w(
                        TAG,
                        "Could not load ${attempt.backend.name} native libraries.",
                        error,
                    )
                    lastError = IllegalStateException(
                        "Could not load ${attempt.backend.name} native libraries.",
                        error,
                    )
                } catch (error: Exception) {
                    candidate?.let(::closeCandidate)
                    Log.w(
                        TAG,
                        "Could not initialize ${attempt.backend.name} with MTP=${attempt.mtpEnabled}.",
                        error,
                    )
                    lastError = error
                }
            }
            throw IllegalStateException(
                "Gemma 4 E4B could not initialize on GPU or CPU.",
                lastError,
            )
        }
    }

    private suspend fun createConversation(history: List<GemmaChatMessage>): Conversation =
        runtimeMutex.withLock {
            conversation?.close()
            conversation = null
            val activeEngine = engine
                ?: throw IllegalStateException("Gemma engine is not initialized.")
            val initialMessages = history.map { message ->
                if (message.isUser) Message.user(message.text) else Message.model(message.text)
            }
            activeEngine.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(
                        "You are JARVIS, a helpful offline assistant. " +
                            "Answer in Korean when the user writes in Korean. " +
                            "Only provide chat responses; never execute tools or device actions."
                    ),
                    initialMessages = initialMessages,
                    automaticToolCalling = false,
                    samplerConfig = SamplerConfig(
                        topK = 40,
                        topP = 0.95,
                        temperature = 0.7,
                    ),
                    maxOutputToken = MAX_OUTPUT_TOKENS,
                    speculativeDecodingConfig = SpeculativeDecodingConfig(
                        mode = if (runtimeMetrics?.mtpEnabled == true) {
                            SpeculativeDecodingMode.ON
                        } else {
                            SpeculativeDecodingMode.OFF
                        }
                    ),
                )
            ).also { conversation = it }
        }

    private fun restoreChatHistory() {
        val savedJson = historyPreferences.getString(CHAT_HISTORY_KEY, null) ?: return

        try {
            val array = JSONArray(savedJson)
            val restored = mutableListOf<GemmaChatMessage>()

            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val text = item.optString("text", "")
                if (text.isNotBlank()) {
                    restored += GemmaChatMessage(
                        isUser = item.optBoolean("isUser", false),
                        text = text,
                    )
                }
            }

            mutableUiState.update { current ->
                if (current.messages.isEmpty()) {
                    current.copy(messages = restored.takeLast(MAX_PERSISTED_MESSAGES))
                } else {
                    current
                }
            }
        } catch (error: Exception) {
            Log.w(TAG, "Could not restore local chat history.", error)
        }
    }

    private fun persistChatHistory() {
        try {
            val array = JSONArray()
            mutableUiState.value.messages
                .takeLast(MAX_PERSISTED_MESSAGES)
                .filter { it.isUser || it.text.isNotBlank() }
                .forEach { message ->
                    array.put(
                        JSONObject()
                            .put("isUser", message.isUser)
                            .put("text", message.text)
                    )
                }

            historyPreferences.edit()
                .putString(CHAT_HISTORY_KEY, array.toString())
                .apply()
        } catch (error: Exception) {
            Log.w(TAG, "Could not save local chat history.", error)
        }
    }

    private fun boundedHistory(
        messages: List<GemmaChatMessage>,
        promptLength: Int,
    ): List<GemmaChatMessage> {
        var remainingCharacters = MAX_CONTEXT_TEXT_CHARS - promptLength
        val recentMessages = mutableListOf<GemmaChatMessage>()
        for (message in messages.asReversed()) {
            if (message.text.length > remainingCharacters) break
            recentMessages += message
            remainingCharacters -= message.text.length
        }
        return recentMessages.asReversed()
    }

    private fun setEmptyResponseText(index: Int, text: String) {
        mutableUiState.update { current ->
            val messages = current.messages.toMutableList()
            if (index in messages.indices && messages[index].text.isEmpty()) {
                messages[index] = messages[index].copy(text = text)
            }
            current.copy(messages = messages)
        }
    }

    private suspend fun releaseRuntime() {
        runtimeMutex.withLock {
            val currentConversation = conversation
            val currentEngine = engine
            conversation = null
            engine = null
            runtimeMetrics = null
            try {
                currentConversation?.close()
            } catch (error: Exception) {
                Log.e(TAG, "Could not close the Gemma conversation.", error)
                mutableUiState.update {
                    it.copy(error = "대화 리소스 정리에 실패했습니다.")
                }
            } catch (error: LinkageError) {
                Log.e(TAG, "Could not link the Gemma conversation close call.", error)
                mutableUiState.update {
                    it.copy(error = "대화 리소스 정리에 실패했습니다.")
                }
            }
            try {
                currentEngine?.close()
            } catch (error: Exception) {
                Log.e(TAG, "Could not close the Gemma engine.", error)
                mutableUiState.update {
                    it.copy(error = "모델 리소스 정리에 실패했습니다.")
                }
            } catch (error: LinkageError) {
                Log.e(TAG, "Could not link the Gemma engine close call.", error)
                mutableUiState.update {
                    it.copy(error = "모델 리소스 정리에 실패했습니다.")
                }
            }
            if (mutableUiState.value.modelStatus is GemmaModelStatus.Loaded ||
                mutableUiState.value.modelStatus is GemmaModelStatus.Loading
            ) {
                mutableUiState.update { it.copy(modelStatus = GemmaModelStatus.Ready) }
            }
        }
    }

    private fun captureMetrics(
        backend: String,
        mtpEnabled: Boolean,
        initializationMillis: Long,
    ): GemmaRuntimeMetrics {
        val activityManager =
            appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)
        val processMemoryInfo = Debug.MemoryInfo()
        Debug.getMemoryInfo(processMemoryInfo)
        return GemmaRuntimeMetrics(
            backend = backend,
            mtpEnabled = mtpEnabled,
            initializationMillis = initializationMillis,
            appPssMegabytes = processMemoryInfo.totalPss / 1024L,
            availableRamMegabytes = memoryInfo.availMem / (1024L * 1024L),
            thermalStatus = thermalStatus(),
        )
    }

    private fun thermalStatus(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "N/A"
        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        return when (powerManager.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "normal"
            PowerManager.THERMAL_STATUS_LIGHT -> "light"
            PowerManager.THERMAL_STATUS_MODERATE -> "moderate"
            PowerManager.THERMAL_STATUS_SEVERE -> "severe"
            PowerManager.THERMAL_STATUS_CRITICAL -> "critical"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "emergency"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "shutdown"
            else -> "unknown"
        }
    }

    private fun closeCandidate(candidate: Engine) {
        if (!candidate.isInitialized()) return
        try {
            candidate.close()
        } catch (error: Exception) {
            Log.e(TAG, "Could not close an unsuccessful Gemma engine.", error)
        } catch (error: LinkageError) {
            Log.e(TAG, "Could not link the Gemma engine close call.", error)
        }
    }

    private fun isModelUsable(status: GemmaModelStatus): Boolean =
        status is GemmaModelStatus.Ready || status is GemmaModelStatus.Loaded

    private data class EngineAttempt(
        val backend: Backend,
        val mtpEnabled: Boolean,
    )
}
