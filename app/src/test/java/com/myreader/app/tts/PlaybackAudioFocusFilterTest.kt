package com.myreader.app.tts

import android.media.AudioAttributes
import android.media.MediaRecorder
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackAudioFocusFilterTest {

    @Test
    fun excludesNavigationAndAssistantFromMonitoredUsages() {
        assertFalse(PlaybackAudioFocusController.isMonitoredPlaybackUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE))
        assertFalse(PlaybackAudioFocusController.isMonitoredPlaybackUsage(AudioAttributes.USAGE_ASSISTANT))
        assertFalse(PlaybackAudioFocusController.isMonitoredPlaybackUsage(AudioAttributes.USAGE_UNKNOWN))
        assertFalse(PlaybackAudioFocusController.isMonitoredPlaybackUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION))
        assertTrue(PlaybackAudioFocusController.isMonitoredPlaybackUsage(AudioAttributes.USAGE_MEDIA))
        assertTrue(PlaybackAudioFocusController.isMonitoredPlaybackUsage(AudioAttributes.USAGE_GAME))
    }

    @Test
    fun ignoresVoiceRecognitionWakeMicAndBlocksRealRecording() {
        assertFalse(PlaybackAudioFocusController.isBlockingRecordingSource(MediaRecorder.AudioSource.VOICE_RECOGNITION))
        assertFalse(PlaybackAudioFocusController.isBlockingRecordingSource(MediaRecorder.AudioSource.UNPROCESSED))
        assertTrue(PlaybackAudioFocusController.isBlockingRecordingSource(MediaRecorder.AudioSource.MIC))
        assertTrue(PlaybackAudioFocusController.isBlockingRecordingSource(MediaRecorder.AudioSource.CAMCORDER))
    }
}
