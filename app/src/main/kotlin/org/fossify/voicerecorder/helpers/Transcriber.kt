package org.fossify.voicerecorder.helpers

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.k2fsa.sherpa.onnx.*
import java.io.File
import java.nio.ByteOrder

private const val RATE = 16000
private const val MAX_CHUNK = RATE * 25
private const val TIMEOUT_US = 10_000L

/** Offline pipeline: decode -> speaker diarization -> SenseVoice. */
class Transcriber(private val context: Context) {
    fun run(path: String, isCancelled: () -> Boolean, onProgress: (String) -> Unit): String {
        val samples = decode(path, isCancelled)
        if (isCancelled()) return ""

        val diarizer = OfflineSpeakerDiarization(
            context.assets,
            OfflineSpeakerDiarizationConfig(
                segmentation = OfflineSpeakerSegmentationModelConfig(
                    pyannote = OfflineSpeakerSegmentationPyannoteModelConfig("stt/segmentation.onnx"),
                    numThreads = 4,
                ),
                embedding = SpeakerEmbeddingExtractorConfig(model = "stt/embedding.onnx", numThreads = 4),
                clustering = FastClusteringConfig(numClusters = -1, threshold = 0.5f),
            )
        )
        val segments = try {
            diarizer.process(samples)
        } finally {
            diarizer.release()
        }

        val recognizer = OfflineRecognizer(
            context.assets,
            OfflineRecognizerConfig(
                modelConfig = OfflineModelConfig(
                    senseVoice = OfflineSenseVoiceModelConfig(model = "stt/asr.onnx", language = "auto"),
                    tokens = "stt/tokens.txt",
                    numThreads = 4,
                )
            )
        )
        // speaker id -> label number, in order of first appearance
        val labels = LinkedHashMap<Int, Int>()
        val turns = mutableListOf<Pair<Int, StringBuilder>>()
        try {
            segments.forEachIndexed { index, segment ->
                if (isCancelled()) return ""
                onProgress("${index + 1}/${segments.size}")
                var from = (segment.start * RATE).toInt().coerceIn(0, samples.size)
                val end = (segment.end * RATE).toInt().coerceIn(from, samples.size)
                val text = StringBuilder()
                while (from < end) {
                    val to = minOf(from + MAX_CHUNK, end)
                    val stream = recognizer.createStream()
                    try {
                        stream.acceptWaveform(samples.copyOfRange(from, to), RATE)
                        recognizer.decode(stream)
                        text.append(recognizer.getResult(stream).text)
                    } finally {
                        stream.release()
                    }
                    from = to
                }
                if (text.isNotBlank()) {
                    val label = labels.getOrPut(segment.speaker) { labels.size + 1 }
                    if (turns.lastOrNull()?.first == label) {
                        turns.last().second.append(text)
                    } else {
                        turns.add(label to text)
                    }
                }
            }
        } finally {
            recognizer.release()
        }
        return turns.joinToString("\n\n") { (label, text) ->
            context.getString(org.fossify.voicerecorder.R.string.speaker_line, label, text.toString())
        }
    }

    /** Decodes any platform supported audio file to 16 kHz mono floats. */
    private fun decode(path: String, isCancelled: () -> Boolean): FloatArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var out = FloatArray(RATE * 60)
        var size = 0
        try {
            val uri = if (path.startsWith("content:")) Uri.parse(path) else Uri.fromFile(File(path))
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).first {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/")
            }
            extractor.selectTrack(track)
            var format = extractor.getTrackFormat(track)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            // resampling state: average all source frames that fall into one output sample
            var phase = 0L
            var sum = 0f
            var count = 0
            while (!isCancelled()) {
                if (!inputDone) {
                    val i = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (i >= 0) {
                        val read = extractor.readSampleData(decoder.getInputBuffer(i)!!, 0)
                        if (read < 0) {
                            decoder.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(i, 0, read, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val o = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) format = decoder.outputFormat
                if (o < 0) continue

                val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                val isFloat = format.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                    format.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                val buffer = decoder.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                buffer.position(info.offset)
                buffer.limit(info.offset + info.size)
                while (buffer.remaining() >= channels * (if (isFloat) 4 else 2)) {
                    var frame = 0f
                    repeat(channels) { frame += if (isFloat) buffer.float else buffer.short / 32768f }
                    sum += frame / channels
                    count++
                    phase += RATE
                    if (phase >= rate) {
                        val value = sum / count
                        while (phase >= rate) {
                            if (size == out.size) out = out.copyOf(size + size / 2)
                            out[size++] = value
                            phase -= rate
                        }
                        sum = 0f
                        count = 0
                    }
                }
                decoder.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        } finally {
            codec?.release()
            extractor.release()
        }
        return out.copyOf(size)
    }
}
