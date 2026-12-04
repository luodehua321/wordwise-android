package com.yuxuan.lingo

import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.yuxuan.lingo.ui.LingoApp
import com.yuxuan.lingo.feedback.InteractionFeedback
import com.yuxuan.lingo.speech.WordSpeech
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private lateinit var feedback: InteractionFeedback
    private lateinit var wordSpeech: WordSpeech

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) exportBackupTo(uri)
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) importBackupFrom(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // App renders a light warm-alabaster canvas; keep system bar icons dark even in system dark mode.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        feedback = InteractionFeedback(this, window.decorView)
        wordSpeech = WordSpeech(this)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val speechStatus by wordSpeech.status.collectAsStateWithLifecycle()
            // Count startup as ready only once a word (or completed session) is
            // usable, rather than when the initial loading surface is painted.
            ReportDrawnWhen { !state.isLoading && state.errorMessage == null }
            LingoApp(
                state = state,
                onSpeak = wordSpeech::speak,
                speechStatus = speechStatus,
                onOpenTtsSettings = {
                    wordSpeech.markSettingsOpened()
                    WordSpeech.openSystemTtsSettings(this@MainActivity)
                },
                onProbeSpeech = wordSpeech::probe,
                onStopSpeech = wordSpeech::stop,
                onExportBackup = {
                    exportBackupLauncher.launch("wordwise-backup-${LocalDate.now()}.json")
                },
                onImportBackup = {
                    importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
            ) { action ->
                if (viewModel.dispatch(action)) feedback.play(action, viewModel.state.value.feedback)
            }
        }
    }

    private fun exportBackupTo(uri: Uri) {
        lifecycleScope.launch {
            val payload = viewModel.exportBackupJson().getOrElse {
                Toast.makeText(applicationContext, "导出失败，请稍后重试", Toast.LENGTH_LONG).show()
                return@launch
            }
            val written = runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                        it.write(payload)
                    } ?: error("无法写入所选文件")
                }
            }
            val msg = if (written.isSuccess) "学习记录已导出到本地文件" else "写入备份文件失败，请重试"
            Toast.makeText(applicationContext, msg, Toast.LENGTH_LONG).show()
        }
    }

    private fun importBackupFrom(uri: Uri) {
        lifecycleScope.launch {
            val raw = runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: error("无法读取所选文件")
                }
            }.getOrElse {
                Toast.makeText(applicationContext, "读取备份文件失败，请确认文件完整", Toast.LENGTH_LONG).show()
                return@launch
            }
            viewModel.importBackupJson(raw).onSuccess { summary ->
                val skipped = if (summary.skippedUnknownWords > 0) "（已跳过 ${summary.skippedUnknownWords} 个当前词库未收录词条）" else ""
                Toast.makeText(
                    applicationContext,
                    "已恢复 ${summary.restoredProgressCount} 个单词进度、${summary.restoredLogCount} 条记录$skipped",
                    Toast.LENGTH_LONG,
                ).show()
            }.onFailure { error ->
                val detail = error.message?.takeIf { error is IllegalArgumentException && it.isNotBlank() }
                    ?: "备份文件格式无效或已损坏"
                Toast.makeText(applicationContext, "导入失败：$detail", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        feedback.setForeground(true)
        wordSpeech.refreshIfUnavailable()
        viewModel.setStudyForeground(true)
        viewModel.refreshStats()
    }

    override fun onPause() {
        wordSpeech.stop()
        viewModel.setStudyForeground(false)
        feedback.setForeground(false)
        super.onPause()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        viewModel.userInteracted()
    }

    override fun onDestroy() {
        wordSpeech.close()
        feedback.close()
        super.onDestroy()
    }

}
