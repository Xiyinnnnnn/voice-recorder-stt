package org.fossify.voicerecorder.activities

import android.os.Bundle
import android.view.WindowManager
import org.fossify.commons.extensions.copyToClipboard
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.voicerecorder.R
import org.fossify.voicerecorder.databinding.ActivityTranscribeBinding
import org.fossify.voicerecorder.helpers.Transcriber
import java.util.concurrent.Executors

const val EXTRA_PATH = "path"
const val EXTRA_TITLE = "title"

// one worker: never load two sets of models at the same time
private val worker = Executors.newSingleThreadExecutor()

class TranscribeActivity : SimpleActivity() {
    private val binding by viewBinding(ActivityTranscribeBinding::inflate)

    @Volatile
    private var cancelled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupEdgeToEdge(padBottomSystem = listOf(binding.transcribeScroll))
        setupMaterialScrollListener(binding.transcribeScroll, binding.transcribeAppbar)
        binding.transcribeToolbar.title = intent.getStringExtra(EXTRA_TITLE)
        binding.transcribeText.setText(R.string.transcribing)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        transcribe()
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.transcribeAppbar, NavigationIcon.Arrow)
        updateTextColors(binding.transcribeScroll)
    }

    override fun onDestroy() {
        cancelled = true
        super.onDestroy()
    }

    private fun transcribe() {
        val path = intent.getStringExtra(EXTRA_PATH) ?: return finish()
        val context = applicationContext
        worker.execute {
            if (cancelled) return@execute
            val result = try {
                Transcriber(context).run(path, { cancelled }) { progress ->
                    show(context.getString(R.string.transcribing) + " " + progress)
                }.ifEmpty { context.getString(R.string.no_speech) }
            } catch (e: OutOfMemoryError) {
                e.toString()
            } catch (e: Exception) {
                e.toString()
            }
            show(result, done = true)
        }
    }

    private fun show(text: String, done: Boolean = false) = runOnUiThread {
        if (cancelled) return@runOnUiThread
        binding.transcribeText.text = text
        if (done) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            binding.transcribeCopy.setOnClickListener { copyToClipboard(text) }
            binding.transcribeCopy.isEnabled = true
        }
    }
}
