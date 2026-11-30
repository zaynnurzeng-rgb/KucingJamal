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
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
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
    private val clipNameByIndex = mutableMapOf<Int, String>()
    private val clipDurationByIndex = mutableMapOf<Int, Float>()

    // Snapshot rest pose asli tiap tulang agar tidak pernah terjadi sisa transform / bibir penyok
    private var restBoneEntities = IntArray(0)
    private var restBoneMatrices = Array(0) { FloatArray(16) }

    // Stabilizer posisi XZ & kunci lantai Y (anti-menjauh & anti-amblas)
    private val catBaseRootMat = FloatArray(16)
    private val adjustedRootMat = FloatArray(16)
    private val tmpWorldMat = FloatArray(16)
    private var trackedBoneEntity: Int = 0
    private var refWorldX: Float = 0f
    private var refWorldZ: Float = 0f
    private var floorCheckEntities = IntArray(0)
    private var refMinBoneY: Float = 0.02f

    // Tulang untuk pose pegang telinga saat mendengarkan (2-Bone IK)
    private var listenUpperArmEntity: Int = 0
    private var listenForearmEntity: Int = 0
    private var listenHandEntity: Int = 0
    private var listenHeadEntity: Int = 0
    private var listenEarEntity: Int = 0
    private var listenBlend: Float = 0f

    // Mesh rongga mulut/gigi/lidah (Object_122) disembunyikan saat mulut tertutup agar tidak menembus dagu
    private var mouthMeshEntity: Int = 0
    private var isMouthMeshVisible: Boolean = true
    private val closedMouthClips = setOf(
        "breathingl", "happyl", "hungryl", "sleepyl", "listenl",
        "swipepurrsl", "reactioneyerolla", "reactionsighsa",
        "shouldershrugl", "blinkad", "blinkah", "blinkas"
    )

    private var isActive = false
    private var isDestroyed = false
    private var lastFrameNanos = 0L
    private var totalElapsedSec = 0f

    // Status animasi 3D
    private var currentClipIndex = 0
    private var currentClipTime = 0f
    private var idleAnimTime = 0f
    private var voiceHoldSec = 0f
    private var currentClipLoops = true
    private var clipQueue = ArrayDeque<Pair<Int, Boolean>>()

    var idleClipName: String = "breathingL"
        set(value) {
            val changed = field != value
            field = value
            if (changed && !isOneShotRunning && !isLoopOverride) {
                switchToClip(resolveClip(value), loop = true)
            }
        }

    var speedMultiplier: Float = 1.0f
    var speechAmplitudeProvider: () -> Float = { 0f }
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
                camera.setProjection(46.0, aspect, 0.05, 80.0, Camera.Fov.VERTICAL)
            }
        }
    }

    private fun setupLighting() {
        skybox = Skybox.Builder()
            .color(0.56f, 0.82f, 0.98f, 1.0f)
            .build(engine)
        scene.skybox = skybox

        indirectLight = IndirectLight.Builder()
            .irradiance(1, floatArrayOf(0.94f, 0.94f, 0.97f))
            .intensity(36_000f)
            .build(engine)
        scene.indirectLight = indirectLight

        keyLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.97f, 0.92f)
            .intensity(94_000f)
            .direction(-0.26f, -0.64f, -0.72f)
            .castShadows(false)
            .build(engine, keyLightEntity)
        scene.addEntity(keyLightEntity)

        fillLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(0.88f, 0.93f, 1.0f)
            .intensity(38_000f)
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

    private fun applyPreTransform(entity: Int, scale: Float, tx: Float, ty: Float, tz: Float): FloatArray? {
        val tm = engine.transformManager
        val inst = tm.getInstance(entity)
        if (inst == 0) return null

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
        return combined
    }

    private fun loadRoomAsset() {
        val buf = readAssetBuffer("models/jamal_room.glb") ?: return
        val asset = assetLoader.createAsset(buf) ?: return
        resourceLoader.loadResources(asset)
        asset.releaseSourceData()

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

        val ampEntity = asset.getFirstEntityByName("Furniture-TomDefault-Amplifier")
        if (ampEntity != 0) {
            applyPreTransform(ampEntity, 1f, -1.05f, 0f, -1.45f)
        }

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

    private fun snapshotRestPose(asset: FilamentAsset) {
        val tm = engine.transformManager
        val entities = ArrayList<Int>()
        val matrices = ArrayList<FloatArray>()
        for (e in asset.entities) {
            if (e == asset.root) continue
            val inst = tm.getInstance(e)
            if (inst != 0) {
                val m = FloatArray(16)
                tm.getTransform(inst, m)
                entities.add(e)
                matrices.add(m)
            }
        }
        restBoneEntities = entities.toIntArray()
        restBoneMatrices = matrices.toTypedArray()
    }

    private fun resetBonesToRestPose(asset: FilamentAsset) {
        val tm = engine.transformManager
        tm.openLocalTransformTransaction()
        val rootInst = tm.getInstance(asset.root)
        if (rootInst != 0) {
            tm.setTransform(rootInst, catBaseRootMat)
        }
        for (i in restBoneEntities.indices) {
            val inst = tm.getInstance(restBoneEntities[i])
            if (inst != 0) {
                tm.setTransform(inst, restBoneMatrices[i])
            }
        }
        tm.commitLocalTransformTransaction()
    }

    private fun resolveListenBones(asset: FilamentAsset) {
        fun byExactOrToken(exact: String, tokens: List<String>, needRight: Boolean): Int {
            if (exact.isNotEmpty()) {
                val direct = asset.getFirstEntityByName(exact)
                if (direct != 0) return direct
            }
            for (e in restBoneEntities) {
                val lo = asset.getName(e)?.lowercase().orEmpty()
                val rightOk = !needRight ||
                    lo.startsWith("r_") || "_r_" in lo || lo.endswith_safe("_r") ||
                    lo.endswith_safe(".r") || "right" in lo || lo.startsWith("rt_")
                if (rightOk && tokens.any { it in lo }) return e
            }
            return 0
        }

        listenUpperArmEntity = byExactOrToken("r_lowArm_00_skn_080_91", listOf("uparm", "upperarm", "arm"), true)
        listenForearmEntity = byExactOrToken("r_radiusRibbon_03_skn_081_92", listOf("loarm", "forearm", "elbow"), true)
        listenHandEntity = byExactOrToken("r_wrist_00_skn_082_93", listOf("hand", "wrist", "paw"), true)
        listenHeadEntity = byExactOrToken("c_head_00_skn_012_21", listOf("head"), false)
        listenEarEntity = byExactOrToken("r_ear_skn_055_64", listOf("ear"), true)
    }

    private fun String.endswith_safe(suffix: String): Boolean = this.endsWith(suffix)

    private fun setupTrackingInIdlePose(asset: FilamentAsset) {
        val tm = engine.transformManager
        val preferred = listOf("pelvis", "hips", "hip", "spine", "torso", "body")
        var chosen = 0
        for (token in preferred) {
            val found = restBoneEntities.firstOrNull { e ->
                asset.getName(e)?.lowercase()?.contains(token) == true
            }
            if (found != null) {
                chosen = found
                break
            }
        }

        val floorCandidates = ArrayList<Int>()
        var minY = Float.MAX_VALUE
        var bestDistToCenter = Float.MAX_VALUE

        for (e in restBoneEntities) {
            val inst = tm.getInstance(e)
            if (inst == 0) continue
            tm.getWorldTransform(inst, tmpWorldMat)
            val wx = tmpWorldMat[12]
            val wy = tmpWorldMat[13]
            val wz = tmpWorldMat[14]

            if (chosen == 0) {
                val dx = wx - 0f
                val dy = wy - 0.45f
                val dz = wz - 0.15f
                val dSq = dx * dx + dy * dy + dz * dz
                if (dSq < bestDistToCenter) {
                    bestDistToCenter = dSq
                    chosen = e
                }
            }

            if (abs(wx) < 0.65f && abs(wz - 0.15f) < 0.65f && wy in 0.015f..1.15f) {
                floorCandidates.add(e)
                if (wy < minY) minY = wy
            }
        }

        trackedBoneEntity = if (chosen != 0) chosen else asset.root
        val trackedInst = tm.getInstance(trackedBoneEntity)
        if (trackedInst != 0) {
            tm.getWorldTransform(trackedInst, tmpWorldMat)
            refWorldX = tmpWorldMat[12]
            refWorldZ = tmpWorldMat[14]
        }
        floorCheckEntities = floorCandidates.toIntArray()
        refMinBoneY = if (minY < Float.MAX_VALUE) minY else 0.02f
    }

    private fun loadCatAsset() {
        val buf = readAssetBuffer("models/jamal_3d.glb") ?: return
        val asset = assetLoader.createAsset(buf) ?: return
        resourceLoader.loadResources(asset)
        asset.releaseSourceData()

        val box = asset.boundingBox
        val center = box.center
        val half = box.halfExtent
        val height = (half[1] * 2f).coerceAtLeast(0.001f)
        val scale = 1.05f / height
        val minY = center[1] - half[1]
        val tx = -center[0] * scale
        val ty = -minY * scale + 0.02f
        val tz = -center[2] * scale + 0.15f

        val baseMat = applyPreTransform(asset.root, scale, tx, ty, tz)
        if (baseMat != null) {
            System.arraycopy(baseMat, 0, catBaseRootMat, 0, 16)
        } else {
            Matrix.setIdentityM(catBaseRootMat, 0)
        }
        scene.addEntities(asset.entities)

        mouthMeshEntity = asset.getFirstEntityByName("Object_122")
            .takeIf { it != 0 }
            ?: asset.renderableEntities.getOrNull(2)
            ?: 0
        setMouthMeshVisible(false)

        snapshotRestPose(asset)
        resolveListenBones(asset)

        val animator = asset.instance.animator
        clipIndexByName.clear()
        clipNameByIndex.clear()
        clipDurationByIndex.clear()
        for (i in 0 until animator.animationCount) {
            val name = animator.getAnimationName(i)
            clipIndexByName[name.lowercase()] = i
            clipNameByIndex[i] = name
            clipDurationByIndex[i] = animator.getAnimationDuration(i).coerceAtLeast(0.15f)
        }

        catAsset = asset
        currentClipIndex = resolveClip(idleClipName)
        currentClipTime = 0f
        currentClipLoops = true

        if (animator.animationCount > 0) {
            resetBonesToRestPose(asset)
            animator.applyAnimation(currentClipIndex, 0f)
            setupTrackingInIdlePose(asset)
            animator.updateBoneMatrices()
        }
    }

    private fun setMouthMeshVisible(visible: Boolean) {
        if (mouthMeshEntity == 0 || isMouthMeshVisible == visible) return
        isMouthMeshVisible = visible
        if (visible) {
            scene.addEntity(mouthMeshEntity)
        } else {
            scene.removeEntity(mouthMeshEntity)
        }
    }

    private fun resolveClip(name: String): Int {
        clipIndexByName[name.lowercase()]?.let { return it }
        clipIndexByName["breathingl"]?.let { return it }
        return 0
    }

    private fun switchToClip(targetIdx: Int, loop: Boolean) {
        if (targetIdx == currentClipIndex && loop == currentClipLoops) return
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

    // --- Helper Matematika 3D untuk Pose Pegang Telinga (2-Bone IK) ---
    private fun quatFromAxisAngle(ax: Float, ay: Float, az: Float, deg: Float): FloatArray {
        val half = (deg * Math.PI / 180.0).toFloat() * 0.5f
        val s = sin(half)
        return floatArrayOf(ax * s, ay * s, az * s, cos(half))
    }

    private fun quatMul(a: FloatArray, b: FloatArray): FloatArray = floatArrayOf(
        a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
        a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
        a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
        a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]
    )

    private fun quatFromUnitVectors(u: FloatArray, v: FloatArray): FloatArray {
        val d = (u[0] * v[0] + u[1] * v[1] + u[2] * v[2]).coerceIn(-1f, 1f)
        if (d > 0.9998f) return floatArrayOf(0f, 0f, 0f, 1f)
        if (d < -0.9998f) {
            var ox = 0f
            var oy = 0f
            var oz = 1f
            if (abs(u[2]) > 0.9f) {
                ox = 0f; oy = 1f; oz = 0f
            }
            val cx = u[1] * oz - u[2] * oy
            val cy = u[2] * ox - u[0] * oz
            val cz = u[0] * oy - u[1] * ox
            val cl = sqrt(cx * cx + cy * cy + cz * cz).coerceAtLeast(1e-6f)
            return floatArrayOf(cx / cl, cy / cl, cz / cl, 0f)
        }
        val cx = u[1] * v[2] - u[2] * v[1]
        val cy = u[2] * v[0] - u[0] * v[2]
        val cz = u[0] * v[1] - u[1] * v[0]
        val w = 1f + d
        val l = sqrt(cx * cx + cy * cy + cz * cz + w * w).coerceAtLeast(1e-6f)
        return floatArrayOf(cx / l, cy / l, cz / l, w / l)
    }

    private fun quatScaleFromIdentity(q: FloatArray, t: Float): FloatArray {
        val sign = if (q[3] < 0f) -1f else 1f
        val x = q[0] * sign
        val y = q[1] * sign
        val z = q[2] * sign
        val w = (q[3] * sign).coerceIn(-1f, 1f)
        val halfAngle = acos(w)
        val sinHalf = sin(halfAngle)
        if (sinHalf < 1e-5f) return floatArrayOf(0f, 0f, 0f, 1f)
        val newHalf = halfAngle * t.coerceIn(0f, 1f)
        val s = sin(newHalf) / sinHalf
        return floatArrayOf(x * s, y * s, z * s, cos(newHalf))
    }

    private fun quatToMat3(q: FloatArray): FloatArray {
        val x = q[0]; val y = q[1]; val z = q[2]; val w = q[3]
        return floatArrayOf(
            1f - 2f * (y * y + z * z), 2f * (x * y + z * w), 2f * (x * z - y * w),
            2f * (x * y - z * w), 1f - 2f * (x * x + z * z), 2f * (y * z + x * w),
            2f * (x * z + y * w), 2f * (y * z - x * w), 1f - 2f * (x * x + y * y)
        )
    }

    private fun mul3(a: FloatArray, b: FloatArray): FloatArray {
        val out = FloatArray(9)
        for (c in 0..2) {
            for (r in 0..2) {
                out[c * 3 + r] =
                    a[0 * 3 + r] * b[c * 3 + 0] +
                    a[1 * 3 + r] * b[c * 3 + 1] +
                    a[2 * 3 + r] * b[c * 3 + 2]
            }
        }
        return out
    }

    private fun transpose3(a: FloatArray): FloatArray = floatArrayOf(
        a[0], a[3], a[6],
        a[1], a[4], a[7],
        a[2], a[5], a[8]
    )

    private fun getWorldPos(entity: Int): FloatArray? {
        if (entity == 0) return null
        val inst = engine.transformManager.getInstance(entity)
        if (inst == 0) return null
        engine.transformManager.getWorldTransform(inst, tmpWorldMat)
        return floatArrayOf(tmpWorldMat[12], tmpWorldMat[13], tmpWorldMat[14])
    }

    private fun applyWorldRotationToBone(boneEntity: Int, worldQuat: FloatArray) {
        if (boneEntity == 0) return
        val tm = engine.transformManager
        val inst = tm.getInstance(boneEntity)
        if (inst == 0) return

        val localMat = FloatArray(16)
        val worldMat = FloatArray(16)
        val invLocal = FloatArray(16)
        val parentWorld = FloatArray(16)
        tm.getTransform(inst, localMat)
        tm.getWorldTransform(inst, worldMat)
        if (!Matrix.invertM(invLocal, 0, localMat, 0)) return
        Matrix.multiplyMM(parentWorld, 0, worldMat, 0, invLocal, 0)

        val rp = FloatArray(9)
        for (c in 0..2) {
            val bx = parentWorld[c * 4 + 0]
            val by = parentWorld[c * 4 + 1]
            val bz = parentWorld[c * 4 + 2]
            val len = sqrt(bx * bx + by * by + bz * bz).coerceAtLeast(1e-6f)
            rp[c * 3 + 0] = bx / len
            rp[c * 3 + 1] = by / len
            rp[c * 3 + 2] = bz / len
        }

        val rw = quatToMat3(worldQuat)
        val deltaLocal = mul3(mul3(transpose3(rp), rw), rp)

        val oldLocal3 = floatArrayOf(
            localMat[0], localMat[1], localMat[2],
            localMat[4], localMat[5], localMat[6],
            localMat[8], localMat[9], localMat[10]
        )
        val newLocal3 = mul3(deltaLocal, oldLocal3)

        localMat[0] = newLocal3[0]; localMat[1] = newLocal3[1]; localMat[2] = newLocal3[2]
        localMat[4] = newLocal3[3]; localMat[5] = newLocal3[4]; localMat[6] = newLocal3[5]
        localMat[8] = newLocal3[6]; localMat[9] = newLocal3[7]; localMat[10] = newLocal3[8]
        tm.setTransform(inst, localMat)
    }

    private fun applyHandToEarPose(blend: Float) {
        val b = blend.coerceIn(0f, 1f)
        if (b <= 0.001f) return
        val sPos = getWorldPos(listenUpperArmEntity) ?: return
        val ePos = getWorldPos(listenForearmEntity) ?: return
        val wPos = getWorldPos(listenHandEntity) ?: return
        val hPos = getWorldPos(listenHeadEntity)
        val sideSign = if (hPos != null && sPos[0] > hPos[0]) 1f else -1f

        // 1. Miringkan kepala sedikit ke arah tangan kanan agar telinga condong mendengarkan
        if (listenHeadEntity != 0) {
            val bob = sin(totalElapsedSec * 2.2f) * 1.4f
            val qRoll = quatFromAxisAngle(0f, 0f, 1f, (-sideSign * 12f + bob) * b)
            val qYaw = quatFromAxisAngle(0f, 1f, 0f, (-sideSign * 14f) * b)
            val qPitch = quatFromAxisAngle(1f, 0f, 0f, 5f * b)
            applyWorldRotationToBone(listenHeadEntity, quatMul(qYaw, quatMul(qRoll, qPitch)))
        }

        // 2. Hitung target telinga setelah kepala miring
        val earPos = getWorldPos(listenEarEntity)
        val headAfter = getWorldPos(listenHeadEntity)
        val target = when {
            earPos != null -> floatArrayOf(
                earPos[0] + sideSign * 0.055f,
                earPos[1] - 0.035f + sin(totalElapsedSec * 2.2f) * 0.005f,
                earPos[2] + 0.045f
            )
            headAfter != null -> floatArrayOf(
                headAfter[0] + sideSign * 0.19f,
                headAfter[1] + 0.08f,
                headAfter[2] + 0.05f
            )
            else -> floatArrayOf(
                sPos[0] + sideSign * 0.08f,
                sPos[1] + 0.24f,
                sPos[2] + 0.06f
            )
        }

        // 3. 2-Bone Analytic IK untuk bahu -> siku -> tangan menangkup telinga
        val u1x = ePos[0] - sPos[0]; val u1y = ePos[1] - sPos[1]; val u1z = ePos[2] - sPos[2]
        val l1 = sqrt(u1x * u1x + u1y * u1y + u1z * u1z)
        val u2x = wPos[0] - ePos[0]; val u2y = wPos[1] - ePos[1]; val u2z = wPos[2] - ePos[2]
        val l2 = sqrt(u2x * u2x + u2y * u2y + u2z * u2z)
        if (l1 < 1e-4f || l2 < 1e-4f) return

        val tx = target[0] - sPos[0]
        val ty = target[1] - sPos[1]
        val tz = target[2] - sPos[2]
        val dRaw = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-5f)
        val minD = abs(l1 - l2) + 0.008f
        val maxD = (l1 + l2) * 0.94f
        val d = dRaw.coerceIn(minD, maxD)
        val dx = tx / dRaw; val dy = ty / dRaw; val dz = tz / dRaw

        val cosA = ((l1 * l1 + d * d - l2 * l2) / (2f * l1 * d)).coerceIn(-1f, 1f)
        val a = l1 * cosA
        val h = sqrt((l1 * l1 - a * a).coerceAtLeast(0f))

        // Pole vector: siku menekuk alami ke samping luar & agak ke depan
        val px = sideSign * 1.0f
        val py = -0.22f
        val pz = 0.42f
        val pd = px * dx + py * dy + pz * dz
        var bx = px - dx * pd
        var by = py - dy * pd
        var bz = pz - dz * pd
        val bLen = sqrt(bx * bx + by * by + bz * bz).coerceAtLeast(1e-5f)
        bx /= bLen; by /= bLen; bz /= bLen

        val eTarget = floatArrayOf(
            sPos[0] + dx * a + bx * h,
            sPos[1] + dy * a + by * h,
            sPos[2] + dz * a + bz * h
        )
        val tClamped = floatArrayOf(
            sPos[0] + dx * d,
            sPos[1] + dy * d,
            sPos[2] + dz * d
        )

        val curUpperDir = floatArrayOf(u1x / l1, u1y / l1, u1z / l1)
        val desUpperX = eTarget[0] - sPos[0]
        val desUpperY = eTarget[1] - sPos[1]
        val desUpperZ = eTarget[2] - sPos[2]
        val desUpperLen = sqrt(desUpperX * desUpperX + desUpperY * desUpperY + desUpperZ * desUpperZ).coerceAtLeast(1e-5f)
        val desUpperDir = floatArrayOf(desUpperX / desUpperLen, desUpperY / desUpperLen, desUpperZ / desUpperLen)

        val qUpper = quatScaleFromIdentity(quatFromUnitVectors(curUpperDir, desUpperDir), b)
        applyWorldRotationToBone(listenUpperArmEntity, qUpper)

        val eNow = getWorldPos(listenForearmEntity) ?: return
        val wNow = getWorldPos(listenHandEntity) ?: return
        val f1x = wNow[0] - eNow[0]; val f1y = wNow[1] - eNow[1]; val f1z = wNow[2] - eNow[2]
        val f1Len = sqrt(f1x * f1x + f1y * f1y + f1z * f1z).coerceAtLeast(1e-5f)
        val curForeDir = floatArrayOf(f1x / f1Len, f1y / f1Len, f1z / f1Len)

        val f2x = tClamped[0] - eNow[0]; val f2y = tClamped[1] - eNow[1]; val f2z = tClamped[2] - eNow[2]
        val f2Len = sqrt(f2x * f2x + f2y * f2y + f2z * f2z).coerceAtLeast(1e-5f)
        val desForeDir = floatArrayOf(f2x / f2Len, f2y / f2Len, f2z / f2Len)

        val qFore = quatScaleFromIdentity(quatFromUnitVectors(curForeDir, desForeDir), b)
        applyWorldRotationToBone(listenForearmEntity, qFore)
    }

    private fun stabilizeRootPosition(asset: FilamentAsset) {
        val tm = engine.transformManager
        val rootInst = tm.getInstance(asset.root)
        if (rootInst == 0) return

        var corrX = 0f
        var corrZ = 0f
        val trackedInst = tm.getInstance(trackedBoneEntity)
        if (trackedInst != 0) {
            tm.getWorldTransform(trackedInst, tmpWorldMat)
            val dx = tmpWorldMat[12] - refWorldX
            val dz = tmpWorldMat[14] - refWorldZ
            corrX = dx.coerceIn(-0.04f, 0.04f) - dx
            corrZ = dz.coerceIn(-0.04f, 0.04f) - dz
        }

        var minBoneY = Float.MAX_VALUE
        for (e in floorCheckEntities) {
            val inst = tm.getInstance(e)
            if (inst != 0) {
                tm.getWorldTransform(inst, tmpWorldMat)
                val wy = tmpWorldMat[13]
                if (wy < minBoneY) minBoneY = wy
            }
        }
        val liftY = if (minBoneY < Float.MAX_VALUE) {
            (refMinBoneY - minBoneY).coerceIn(0f, 0.55f)
        } else {
            0f
        }

        System.arraycopy(catBaseRootMat, 0, adjustedRootMat, 0, 16)
        adjustedRootMat[12] += corrX
        adjustedRootMat[13] += liftY
        adjustedRootMat[14] += corrZ
        tm.setTransform(rootInst, adjustedRootMat)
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

        val swayX = sin(totalElapsedSec * 0.45f) * 0.035
        val swayY = sin(totalElapsedSec * 0.30f) * 0.012
        camera.lookAt(
            swayX, 0.72 + swayY, 2.68,
            0.0, 0.45, 0.15,
            0.0, 1.0, 0.0
        )

        val asset = catAsset
        val animator = asset?.instance?.animator
        if (asset != null && animator != null && animator.animationCount > 0) {
            val idleIdx = resolveClip(idleClipName)
            val idleDur = clipDurationByIndex[idleIdx] ?: 1.5f
            val baseSpeed = speedMultiplier.coerceIn(0.75f, 1.50f)
            idleAnimTime = (idleAnimTime + dt * baseSpeed) % idleDur

            val clipName = clipNameByIndex[currentClipIndex].orEmpty()
            val isTalkClip = clipName.startsWith("talk", ignoreCase = true)
            val isListenClip = clipName.equals("listenL", ignoreCase = true)

            if (isListenClip) {
                listenBlend = (listenBlend + dt / 0.22f).coerceAtMost(1f)
            } else if (isOneShotRunning || isTalkClip) {
                listenBlend = 0f
            } else {
                listenBlend = (listenBlend - dt / 0.22f).coerceAtLeast(0f)
            }

            val shouldLayerCurrent: Boolean
            if (isListenClip) {
                // Jangan mainkan klip listenL yang melambai-lambai; pakai pose pegang telinga 2-Bone IK
                shouldLayerCurrent = false
            } else if (isTalkClip) {
                val amp = speechAmplitudeProvider().coerceIn(0f, 1f)
                if (amp > 0.025f) {
                    voiceHoldSec = 0.14f
                    currentClipTime += dt * baseSpeed * (3.0f + amp * 2.6f)
                    shouldLayerCurrent = true
                } else if (voiceHoldSec > 0f) {
                    voiceHoldSec = (voiceHoldSec - dt).coerceAtLeast(0f)
                    currentClipTime += dt * baseSpeed * 1.4f
                    shouldLayerCurrent = true
                } else {
                    shouldLayerCurrent = false
                }
            } else {
                currentClipTime += dt * baseSpeed * 1.15f
                shouldLayerCurrent = (currentClipIndex != idleIdx)
            }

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
                    switchToClip(idleIdx, loop = true)
                    onOneShotCompleted?.invoke()
                }
            }

            resetBonesToRestPose(asset)
            animator.applyAnimation(idleIdx, idleAnimTime)
            if (shouldLayerCurrent && currentClipIndex != idleIdx) {
                val curDur = clipDurationByIndex[currentClipIndex] ?: 1.5f
                val clampedTime = if (currentClipLoops) {
                    currentClipTime % curDur
                } else {
                    currentClipTime.coerceAtMost(curDur)
                }
                animator.applyAnimation(currentClipIndex, clampedTime)
            }

            val shouldShowMouth = shouldLayerCurrent && !closedMouthClips.contains(clipName.lowercase())
            setMouthMeshVisible(shouldShowMouth)

            stabilizeRootPosition(asset)
            if (listenBlend > 0.001f) {
                applyHandToEarPose(listenBlend)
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
    speechAmplitudeProvider: () -> Float,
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
    LaunchedEffect(speechAmplitudeProvider) {
        controller.speechAmplitudeProvider = speechAmplitudeProvider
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
