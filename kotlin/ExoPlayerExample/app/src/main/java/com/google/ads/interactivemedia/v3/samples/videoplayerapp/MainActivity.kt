/*
 * Copyright 2026 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.ads.interactivemedia.v3.samples.videoplayerapp

// [START app_imports]
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C.CONTENT_TYPE_HLS
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.ima.ImaServerSideAdInsertionMediaSource
import androidx.media3.exoplayer.ima.ImaServerSideAdInsertionUriBuilder
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.google.ads.interactivemedia.v3.api.AdErrorEvent
import com.google.ads.interactivemedia.v3.api.AdEvent
import com.google.ads.interactivemedia.v3.api.ImaSdkFactory
import com.google.ads.interactivemedia.v3.api.ImaSdkSettings

// [END app_imports]

// [START app_variables]
/** Main Activity. */
@OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {

  private lateinit var playerView: PlayerView
  private var player: ExoPlayer? = null
  private var adsLoader: ImaServerSideAdInsertionMediaSource.AdsLoader? = null
  private var adsLoaderState: ImaServerSideAdInsertionMediaSource.AdsLoader.State? = null
  private val imaSdkSettings: ImaSdkSettings by lazy {
    ImaSdkFactory.getInstance().createImaSdkSettings().apply {
      // Set any IMA SDK settings here.
      isDebugMode = true
    }
  }
  private val eventLogs = mutableStateListOf<String>()
  private var isPlayingFallback = false

  // [END app_variables]

  // [START on_create]
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    // Initialize the IMA SDK as early as possible when the app starts. If your app already
    // overrides Application.onCreate(), call this method inside the onCreate() method.
    // https://developer.android.com/topic/performance/vitals/launch-time#app-creation
    ImaSdkFactory.getInstance().initialize(this, imaSdkSettings)

    // PlayerView implements AdViewProvider, which the IMA AdsLoader requires.
    playerView = PlayerView(this)

    // Checks if there is a saved AdsLoader state to be used later when initiating the AdsLoader.
    val adsLoaderStateBundle = savedInstanceState?.getBundle(KEY_ADS_LOADER_STATE)
    if (adsLoaderStateBundle != null) {
      adsLoaderState =
        ImaServerSideAdInsertionMediaSource.AdsLoader.State.fromBundle(adsLoaderStateBundle)
    }

    setContent { DaiPlayerScreen(playerView = playerView, eventLogs = eventLogs) }
  }

  // [END on_create]

  // [START player_events]
  override fun onStart() {
    super.onStart()
    initializePlayer()
    playerView.onResume()
  }

  override fun onStop() {
    playerView.onPause()
    releasePlayer()
    super.onStop()
  }

  override fun onSaveInstanceState(outState: Bundle) {
    super.onSaveInstanceState(outState)
    // Attempts to save the AdsLoader state to handle app backgrounding.
    val state = adsLoaderState
    if (state != null) {
      outState.putBundle(KEY_ADS_LOADER_STATE, state.toBundle())
    }
  }

  // [END player_events]

  // [START release_player]
  private fun releasePlayer() {
    // Clear the player reference and release the player's resources.
    playerView.player = null
    player?.release()
    player = null

    // Release the adsLoader and save its state so that it can be restored later.
    adsLoaderState = adsLoader?.release()
    adsLoader = null
  }

  // [END release_player]

  // [START initialize_player]
  // Create a server side ad insertion (SSAI) AdsLoader.
  private fun createAdsLoader(): ImaServerSideAdInsertionMediaSource.AdsLoader {
    val adsLoaderBuilder = ImaServerSideAdInsertionMediaSource.AdsLoader.Builder(this, playerView)

    // Attempts to set the AdsLoader state if available from a previous session.
    val state = adsLoaderState
    if (state != null) {
      adsLoaderBuilder.setAdsLoaderState(state)
    }

    return adsLoaderBuilder
      .setAdEventListener(buildAdEventListener())
      .setAdErrorListener(buildAdErrorListener())
      .setImaSdkSettings(imaSdkSettings)
      .build()
  }

  private fun initializePlayer() {
    isPlayingFallback = false
    val adsLoader = createAdsLoader()
    this.adsLoader = adsLoader

    // Set up the factory for media sources, passing the ads loader.
    val dataSourceFactory = DefaultDataSource.Factory(this)
    val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

    // MediaSource.Factory to create the ad sources for the current player.
    val adsMediaSourceFactory =
      ImaServerSideAdInsertionMediaSource.Factory(adsLoader, mediaSourceFactory)
    mediaSourceFactory.setServerSideAdInsertionMediaSourceFactory(adsMediaSourceFactory)

    // Create an ExoPlayer and set it as the player for content and ads.
    val player = ExoPlayer.Builder(this).setMediaSourceFactory(mediaSourceFactory).build()
    player.addListener(buildPlayerListener())
    this.player = player
    playerView.player = player
    adsLoader.setPlayer(player)

    // Create the MediaItem to play, specifying the stream URI.
    val ssaiUri = buildLiveStreamUri(SAMPLE_ASSET_KEY, CONTENT_TYPE_HLS)
    val ssaiMediaItem = MediaItem.fromUri(ssaiUri)

    // Prepare the content and ad to be played with ExoPlayer.
    player.setMediaItem(ssaiMediaItem)
    player.prepare()

    // Set playWhenReady. If true, content and ads autoplay.
    player.playWhenReady = false
  }

  /**
   * Builds an IMA SSAI live stream URI for the given asset key and format.
   *
   * @param assetKey The asset key of the live stream.
   * @param format The format of the live stream request, either [CONTENT_TYPE_HLS] or
   *   [androidx.media3.common.C.CONTENT_TYPE_DASH].
   * @return The URI of the live stream.
   */
  private fun buildLiveStreamUri(assetKey: String, format: Int): Uri {
    val adTagParams = emptyMap<String, String>()
    // Update the adTagParams map with any parameters.
    // For more information, see https://support.google.com/admanager/answer/7320899

    return ImaServerSideAdInsertionUriBuilder()
      .setAssetKey(assetKey)
      .setFormat(format)
      .setNetworkCode(NETWORK_CODE)
      .setAdTagParameters(adTagParams)
      .build()
  }

  // [END initialize_player]

  // [START vod_stream_setup]
  /**
   * Builds an IMA SSAI VOD stream URI for the given CMS ID, video ID, and format.
   *
   * @param cmsId The CMS ID of the VOD stream.
   * @param videoId The video ID of the VOD stream.
   * @param format The format of the VOD stream request, either [CONTENT_TYPE_HLS] or
   *   [androidx.media3.common.C.CONTENT_TYPE_DASH].
   * @return The URI of the VOD stream.
   */
  private fun buildVodStreamUri(cmsId: String, videoId: String, format: Int): Uri {
    val adTagParams = emptyMap<String, String>()
    // Update the adTagParams map with any parameters.
    // For more information, see https://support.google.com/admanager/answer/7320899

    return ImaServerSideAdInsertionUriBuilder()
      .setContentSourceId(cmsId)
      .setVideoId(videoId)
      .setFormat(format)
      .setNetworkCode(NETWORK_CODE)
      .setAdTagParameters(adTagParams)
      .build()
  }

  // [END vod_stream_setup]

  private fun buildAdEventListener(): AdEvent.AdEventListener = AdEvent.AdEventListener { event ->
    val eventType = event.type
    if (eventType == AdEvent.AdEventType.AD_PROGRESS) {
      return@AdEventListener
    }
    val log = "IMA event: $eventType"
    eventLogs.add(log)
    Log.i(LOG_TAG, log)
  }

  private fun buildAdErrorListener(): AdErrorEvent.AdErrorListener =
    AdErrorEvent.AdErrorListener { errorEvent ->
      val error = errorEvent.error
      val log = "IMA error: ${error.errorCode} ${error.message}"
      eventLogs.add(log)
      Log.e(LOG_TAG, log)
      playFallbackStream()
    }

  private fun buildPlayerListener(): Player.Listener =
    object : Player.Listener {
      override fun onPlayerError(error: PlaybackException) {
        val log = "Player error: ${error.errorCodeName} ${error.message}"
        eventLogs.add(log)
        Log.e(LOG_TAG, log, error)
        playFallbackStream()
      }
    }

  private fun playFallbackStream() {
    if (isPlayingFallback) {
      return
    }
    val currentPlayer = player ?: return
    isPlayingFallback = true
    val log = "Playing fallback stream."
    eventLogs.add(log)
    Log.i(LOG_TAG, log)
    currentPlayer.setMediaItem(MediaItem.fromUri(FALLBACK_STREAM_URL))
    currentPlayer.prepare()
  }

  companion object {
    private const val KEY_ADS_LOADER_STATE = "ads_loader_state"
    private const val SAMPLE_ASSET_KEY = "c-rArva4ShKVIAkNfy6HUQ"
    private const val FALLBACK_STREAM_URL =
      "https://storage.googleapis.com/interactive-media-ads/media/bbb.m3u8"
    private const val LOG_TAG = "ImaExoPlayerExample"
    private const val NETWORK_CODE = "21775744923"
  }
}

@Composable
private fun DaiPlayerScreen(playerView: PlayerView, eventLogs: List<String>) {
  val scrollState = rememberScrollState()
  val isDarkTheme = isSystemInDarkTheme()
  val backgroundColor = if (isDarkTheme) Color.Black else Color.White
  val textColor = if (isDarkTheme) Color.White else Color.Black

  LaunchedEffect(eventLogs.size) { scrollState.animateScrollTo(scrollState.maxValue) }

  Column(modifier = Modifier.fillMaxSize().background(backgroundColor).safeDrawingPadding()) {
    AndroidView(factory = { playerView }, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f))
    BasicText(
      text = eventLogs.joinToString(separator = "\n"),
      modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(scrollState).padding(16.dp),
      style = TextStyle(color = textColor, fontSize = 16.sp),
    )
  }
}
