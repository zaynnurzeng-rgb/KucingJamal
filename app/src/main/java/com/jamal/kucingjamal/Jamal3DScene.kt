package com.jamal.kucingjamal

import android.content.Context
import android.opengl.Matrix
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.Utils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin
import kotlin.math.sqrt

data class AnimPlayRequest(
    val id: Int,
    val clips: List<String>,
    val loopLast: Boolean = false
)

private object FilamentRuntimeInit {
    @Volatile
    private var initialized = false

    fun ensureInit() {
        if (!initialized) {
            synchronized(this) {
                if (!initialized) {
                    Filament.init()
                    Gltfio.init()
                    Utils.init()
                    initialized = true
                }
            }
        }
    }
}

private class Jamal3DController(private val context: Context) {
    private val engine: Engine
    private val renderer: Renderer
    private val scene: Scene
    private val view: View
    private val cameraEntity: Int
    private val camera: Camera
    private val uiHelper: UiHelper
    private val materialProvider: UbershaderProvider
    private val assetLoader: AssetLoader
    private val resourceLoader: ResourceLoader

    private var swapChain: SwapChain? = null
    private var keyLightEntity: Int = 0
    private var fillLightEntity: Int = 0
    private var indirectLight: IndirectLight? = null
    private var skybox: Skybox? = null

    private var roomAsset: FilamentAsset? = null
    private var catAsset: FilamentAsset? = null
    private val clipIndexByName = mutableMapOf<String, Int>()
    private val clipDurationByIndex = mutableMapOf<Int, Float>()

    private var isActive = false
    private var isDestroyed = false
    private var lastFrameNanos = 0L
    private var totalElapsedSec = 0f

    // Status animasi 3D
    private var currentClipIndex = 0
    private var currentClipTime = 0f
    private var currentClipLoops = true
    private var clipQueue = ArrayDeque<Pair<Int, Boolean>>()

    // Cross-fade halus antar klip
    private var prevClipIndex = -1
    private var prevClipTime = 0f
    private var fadeElapsed = 0f
    private val fadeDuration = 0.22f

    var idleClipName: String = "breathingL"
        set(value) {
            val changed = field != value
            field = value
            if (changed && !isOneShotRunning && !isLoopOverride) {
                switchToClip(resolveClip(value), loop = true)
            }
        }

    var speedMultiplier: Float = 1.0f
    var onOneShotCompleted: (() -> Unit)? = null

    private var isOneShotRunning = false
    private var isLoopOverride = false
    private var lastRequestId = -1

    private val choreographer = Choreographer.getInstance()
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isActive || isDestroyed) return
            choreographer.postFrameCallback(this)
            renderFrame(frameTimeNanos)
        }
    }

    init {
        FilamentRuntimeInit.ensureInit()
        engine = Engine.create()
        renderer = engine.createRenderer()
        scene = engine.createScene()
        view = engine.createView()

        cameraEntity = EntityManager.get().create()
        camera = engine.createCamera(cameraEntity)
        view.scene = scene
        view.camera = camera

        renderer.clearOptions = Renderer.ClearOptions().apply {
            clear = true
            clearColor = floatArrayOf(0.55f, 0.80f, 0.96f, 1.0f)
        }

        setupLighting()

        materialProvider = UbershaderProvider(engine)
        assetLoader = AssetLoader(engine, materialProvider, EntityManager.get())
        resourceLoader = ResourceLoader(engine)

        loadRoomAsset()
        loadCatAsset()

        uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
        uiHelper.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                swapChain?.let { engine.destroySwapChain(it) }
                swapChain = engine.createSwapChain(surface)
            }

            override fun onDetachedFromSurface() {
                swapChain?.let {
                    engine.destroySwapChain(it)
                    engine.flushAndWait()
                    swapChain = null
                }
            }

            override fun onResized(width: Int, height: Int) {
                if (width <= 0 || height <= 0) return
                view.viewport = Viewport(0, 0, width, height)
                val aspect = width.toDouble() / height.toDouble()
                camera.setProjection(42.0, aspect, 0.05, 80.0, Camera.Fov.VERTICAL)
            }
        }
    }

    private fun setupLighting() {
        skybox = Skybox.Builder()
            .color(0.56f, 0.82f, 0.98f, 1.0f)
            .build(engine)
        scene.skybox = skybox

        // Ambient IBL merata agar material PBR kamar & bulu kucing tampil cerah
        indirectLight = IndirectLight.Builder()
            .irradiance(1, floatArrayOf(0.92f, 0.92f, 0.95f))
            .intensity(34_000f)
            .build(engine)
        scene.indirectLight = indirectLight

        // Lampu utama hangat dari depan-atas
        keyLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.97f, 0.92f)
            .intensity(92_000f)
            .direction(-0.28f, -0.68f, -0.68f)
            .castShadows(false)
            .build(engine, keyLightEntity)
        scene.addEntity(keyLightEntity)

        // Lampu pengisi lembut dari sisi kanan-bawah
        fillLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(0.86f, 0.92f, 1.0f)
            .intensity(36_000f)
            .direction(0.55f, 0.25f, -0.80f)
            .castShadows(false)
            .build(engine, fillLightEntity)
        scene.addEntity(fillLightEntity)
    }

    private fun readAssetBuffer(assetPath: String): ByteBuffer? = runCatching {
        val bytes = context.assets.open(assetPath).use { it.readBytes() }
        ByteBuffer.allocateDirect(bytes.size)
            .order(ByteOrder.nativeOrder())
            .apply {
                put(bytes)
                rewind()
            }
    }.getOrNull()

    private fun applyPreTransform(entity: Int, scale: Float, tx: Float, ty: Float, tz: Float) {
        val tm = engine.transformManager
        val inst = tm.getInstance(entity)
        if (inst == 0) return

        val orig = FloatArray(16)
        tm.getTransform(inst, orig)

        val xform = floatArrayOf(
            scale, 0f, 0f, 0f,
            0f, scale, 0f, 0f,
            0f, 0f, scale, 0f,
            tx, ty, tz, 1f
        )
        val combined = FloatArray(16)
        Matrix.multiplyMM(combined, 0, xform, 0, orig, 0)
        tm.setTransform(inst, combined)
    }

    private fun loadRoomAsset() {
        val buf = readAssetBuffer("models/jamal_room.glb") ?: return
        val asset = assetLoader.createAsset(buf) ?: return
        resourceLoader.loadResources(asset)
        asset.releaseSourceData()

        // Normalisasi skala ruangan jika root FBX masih berskala cm (0.01)
        val tm = engine.transformManager
        val wallsEntity = asset.getFirstEntityByName("Walls")
        var roomScale = 1f
        if (wallsEntity != 0) {
            val wi = tm.getInstance(wallsEntity)
            if (wi != 0) {
                val worldMat = FloatArray(16)
                tm.getWorldTransform(wi, worldMat)
                val sy = sqrt(
                    worldMat[4] * worldMat[4] +
                        worldMat[5] * worldMat[5] +
                        worldMat[6] * worldMat[6]
                )
                if (sy > 1e-6f && sy < 0.2f) {
                    roomScale = 1f / sy
                }
            }
        }
        if (roomScale != 1f) {
            applyPreTransform(asset.root, roomScale, 0f, 0f, 0f)
        }

        // Sembunyikan bidang bantu Navmesh / Plane / SkyBox transparan agar tampilan bersih
        val hiddenTokens = listOf("navmesh", "carnextpos", "plane", "skybox")
        for (entity in asset.entities) {
            val name = asset.getName(entity)?.lowercase().orEmpty()
            val shouldHide = hiddenTokens.any { token -> name.contains(token) }
            if (!shouldHide) {
                scene.addEntity(entity)
            }
        }
        roomAsset = asset
    }

    private fun loadCatAsset() {
        val buf = readAssetBuffer("models/jamal_3d.glb") ?: return
        val asset = assetLoader.createAsset(buf) ?: return
        resourceLoader.loadResources(asset)
        asset.releaseSourceData()

        // Normalisasi tinggi karakter menjadi ~1.48 meter tepat di atas karpet kamar
        val box = asset.boundingBox
        val center = box.center
        val half = box.halfExtent
        val height = (half[1] * 2f).coerceAtLeast(0.001f)
        val scale = 1.48f / height
        val minY = center[1] - half[1]
        val tx = -center[0] * scale
        val ty = -minY * scale + 0.02f
        val tz = -center[2] * scale + 0.24f

        applyPreTransform(asset.root, scale, tx, ty, tz)
        scene.addEntities(asset.entities)

        val animator = asset.instance.animator
        clipIndexByName.clear()
        clipDurationByIndex.clear()
        for (i in 0 until animator.animationCount) {
            val name = animator.getAnimationName(i)
            clipIndexByName[name.lowercase()] = i
            clipDurationByIndex[i] = animator.getAnimationDuration(i).coerceAtLeast(0.15f)
        }

        catAsset = asset
        currentClipIndex = resolveClip(idleClipName)
        currentClipTime = 0f
        currentClipLoops = true
        if (animator.animationCount > 0) {
            animator.applyAnimation(currentClipIndex, 0f)
            animator.updateBoneMatrices()
        }
    }

    private fun resolveClip(name: String): Int {
        clipIndexByName[name.lowercase()]?.let { return it }
        clipIndexByName["breathingl"]?.let { return it }
        return 0
    }

    private fun switchToClip(targetIdx: Int, loop: Boolean) {
        if (targetIdx == currentClipIndex && loop == currentClipLoops) return
        prevClipIndex = currentClipIndex
        prevClipTime = currentClipTime
        fadeElapsed = 0f
        currentClipIndex = targetIdx
        currentClipTime = 0f
        currentClipLoops = loop
    }

    fun applyRequest(req: AnimPlayRequest) {
        if (req.id == lastRequestId || req.clips.isEmpty()) return
        lastRequestId = req.id

        clipQueue.clear()
        if (req.loopLast && req.clips.size == 1) {
            val target = resolveClip(req.clips.first())
            val isBackToIdle = req.clips.first().equals(idleClipName, ignoreCase = true)
            isOneShotRunning = false
            isLoopOverride = !isBackToIdle
            switchToClip(target, loop = true)
            return
        }

        isOneShotRunning = !req.loopLast
        isLoopOverride = req.loopLast
        req.clips.forEachIndexed { idx, clipName ->
            val isLast = idx == req.clips.lastIndex
            clipQueue.addLast(resolveClip(clipName) to (isLast && req.loopLast))
        }
        val first = clipQueue.removeFirst()
        switchToClip(first.first, loop = first.second)
    }

    private fun renderFrame(frameTimeNanos: Long) {
        val sc = swapChain ?: return
        val dt = if (lastFrameNanos == 0L) {
            0.016f
        } else {
            ((frameTimeNanos - lastFrameNanos) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.08f)
        }
        lastFrameNanos = frameTimeNanos
        totalElapsedSec += dt

        // Gerak kamera napas halus agar ruangan 3D terasa hidup
        val swayX = sin(totalElapsedSec * 0.45f) * 0.045
        val swayY = sin(totalElapsedSec * 0.30f) * 0.015
        camera.lookAt(
            swayX, 1.02 + swayY, 2.55,
            0.0, 0.80, 0.20,
            0.0, 1.0, 0.0
        )

        val animator = catAsset?.instance?.animator
        if (animator != null && animator.animationCount > 0) {
            val scaledDt = dt * speedMultiplier.coerceIn(0.6f, 1.8f)
            currentClipTime += scaledDt
            val dur = clipDurationByIndex[currentClipIndex] ?: 1.5f

            if (currentClipLoops) {
                currentClipTime %= dur
            } else if (currentClipTime >= dur) {
                if (clipQueue.isNotEmpty()) {
                    val next = clipQueue.removeFirst()
                    switchToClip(next.first, loop = next.second)
                } else {
                    isOneShotRunning = false
                    isLoopOverride = false
                    switchToClip(resolveClip(idleClipName), loop = true)
                    onOneShotCompleted?.invoke()
                }
            }

            val curDur = clipDurationByIndex[currentClipIndex] ?: 1.5f
            val clampedTime = if (currentClipLoops) {
                currentClipTime % curDur
            } else {
                currentClipTime.coerceAtMost(curDur)
            }
            animator.applyAnimation(currentClipIndex, clampedTime)

            if (prevClipIndex >= 0) {
                fadeElapsed += dt
                val alpha = (fadeElapsed / fadeDuration).coerceIn(0f, 1f)
                if (alpha < 1f) {
                    val prevDur = clipDurationByIndex[prevClipIndex] ?: 1.5f
                    animator.applyCrossFade(prevClipIndex, prevClipTime % prevDur, 1f - alpha)
                } else {
                    prevClipIndex = -1
                }
            }

            animator.updateBoneMatrices()
        }

        if (renderer.beginFrame(sc, frameTimeNanos)) {
            renderer.render(view)
            renderer.endFrame()
        }
    }

    fun attachSurfaceView(surfaceView: SurfaceView) {
        uiHelper.attachTo(surfaceView)
    }

    fun resume() {
        if (isDestroyed || isActive) return
        isActive = true
        lastFrameNanos = 0L
        choreographer.postFrameCallback(frameCallback)
    }

    fun pause() {
        if (!isActive) return
        isActive = false
        choreographer.removeFrameCallback(frameCallback)
    }

    fun destroy() {
        if (isDestroyed) return
        pause()
        isDestroyed = true

        runCatching { uiHelper.detach() }
        catAsset?.let {
            runCatching {
                scene.removeEntities(it.entities)
                assetLoader.destroyAsset(it)
            }
        }
        roomAsset?.let {
            runCatching {
                scene.removeEntities(it.entities)
                assetLoader.destroyAsset(it)
            }
        }
        catAsset = null
        roomAsset = null

        runCatching { resourceLoader.destroy() }
        runCatching { materialProvider.destroyMaterials() }
        runCatching { materialProvider.destroy() }
        runCatching { assetLoader.destroy() }

        if (keyLightEntity != 0) {
            runCatching {
                scene.removeEntity(keyLightEntity)
                engine.destroyEntity(keyLightEntity)
                EntityManager.get().destroy(keyLightEntity)
            }
        }
        if (fillLightEntity != 0) {
            runCatching {
                scene.removeEntity(fillLightEntity)
                engine.destroyEntity(fillLightEntity)
                EntityManager.get().destroy(fillLightEntity)
            }
        }
        indirectLight?.let { runCatching { engine.destroyIndirectLight(it) } }
        skybox?.let { runCatching { engine.destroySkybox(it) } }

        runCatching { engine.destroyRenderer(renderer) }
        runCatching { engine.destroyView(view) }
        runCatching { engine.destroyScene(scene) }
        runCatching { engine.destroyCameraComponent(cameraEntity) }
        runCatching { EntityManager.get().destroy(cameraEntity) }
        runCatching { engine.destroy() }
    }
}

@Composable
fun Jamal3DViewport(
    idleClipName: String,
    playRequest: AnimPlayRequest,
    speedMultiplier: Float,
    onOneShotDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val controller = remember { Jamal3DController(context.applicationContext) }

    LaunchedEffect(idleClipName) {
        controller.idleClipName = idleClipName
    }
    LaunchedEffect(speedMultiplier) {
        controller.speedMultiplier = speedMultiplier
    }
    LaunchedEffect(playRequest) {
        controller.applyRequest(playRequest)
    }
    LaunchedEffect(onOneShotDone) {
        controller.onOneShotCompleted = onOneShotDone
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> controller.resume()
                Lifecycle.Event.ON_PAUSE -> controller.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        controller.resume()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.destroy()
        }
    }

    AndroidView(
        factory = { ctx ->
            SurfaceView(ctx).also { sv ->
                controller.attachSurfaceView(sv)
            }
        },
        modifier = modifier
    )
}
