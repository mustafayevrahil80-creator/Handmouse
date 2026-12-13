package com.mustafayev.streetdrive

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.sin

internal class CityRenderer(
    private val onNearbyCarChanged: (String?) -> Unit,
    private val onCharacterChanged: (String) -> Unit
) : GLSurfaceView.Renderer {
    @Volatile var forward = false
    @Volatile var backward = false
    @Volatile var turnLeft = false
    @Volatile var turnRight = false
    @Volatile var joystickX = 0f
    @Volatile var joystickY = 0f
    @Volatile var requestedAction = false
    @Volatile var requestedCharacterChange = false
    @Volatile private var cameraYawOffset = 0f
    @Volatile private var cameraPitchOffset = 0f

    private val player = PlayerState()
    private val cars = mutableListOf(
        Vehicle(4f, -1f, 0f, VehicleModel.COUPÉ),
        Vehicle(-24f, -38f, 90f, VehicleModel.SUV),
        Vehicle(38f, 25f, -90f, VehicleModel.PICKUP)
    )
    private val pedestrians = List(18) { index ->
        Pedestrian(
            x = ((index % 4 - 2) * 38f) + if (index % 2 == 0) -5f else 5f,
            z = ((index * 53) % 250 - 125).toFloat(),
            phase = index * 0.73f,
            outfit = PERSON_COLORS[index % PERSON_COLORS.size]
        )
    }

    private val projection = FloatArray(16)
    private val view = FloatArray(16)
    private val viewProjection = FloatArray(16)
    private val model = FloatArray(16)
    private val mvp = FloatArray(16)
    private var program = 0
    private var positionAttribute = 0
    private var colorUniform = 0
    private var mvpUniform = 0
    private lateinit var cubeVertices: FloatBuffer
    private var previousFrameNanos = 0L
    private var elapsedSeconds = 0f
    private var lastNearbyIndex = -2
    private var reportedCharacter = ""
    private var actionAnimationRemaining = 0f
    private var exitCooldownRemaining = 0f

    @Synchronized
    fun dragCamera(deltaX: Float, deltaY: Float) {
        cameraYawOffset = (cameraYawOffset + deltaX * 0.28f) % 360f
        cameraPitchOffset = (cameraPitchOffset + deltaY * 0.12f).coerceIn(-7f, 16f)
    }

    override fun onSurfaceCreated(unused: javax.microedition.khronos.opengles.GL10?, config: javax.microedition.khronos.egl.EGLConfig?) {
        GLES20.glClearColor(0.47f, 0.69f, 0.84f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        val vertexShader = compileShader(
            GLES20.GL_VERTEX_SHADER,
            """
                uniform mat4 uMvp;
                attribute vec3 aPosition;
                void main() {
                    gl_Position = uMvp * vec4(aPosition, 1.0);
                }
            """.trimIndent()
        )
        val fragmentShader = compileShader(
            GLES20.GL_FRAGMENT_SHADER,
            """
                precision mediump float;
                uniform vec4 uColor;
                void main() {
                    gl_FragColor = uColor;
                }
            """.trimIndent()
        )
        program = GLES20.glCreateProgram().also {
            GLES20.glAttachShader(it, vertexShader)
            GLES20.glAttachShader(it, fragmentShader)
            GLES20.glLinkProgram(it)
        }
        positionAttribute = GLES20.glGetAttribLocation(program, "aPosition")
        colorUniform = GLES20.glGetUniformLocation(program, "uColor")
        mvpUniform = GLES20.glGetUniformLocation(program, "uMvp")
        cubeVertices = ByteBuffer.allocateDirect(CUBE_TRIANGLES.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(CUBE_TRIANGLES)
            .apply { position(0) }
    }

    override fun onSurfaceChanged(unused: javax.microedition.khronos.opengles.GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1)
        Matrix.perspectiveM(projection, 0, 61f, aspect, 0.2f, 260f)
    }

    override fun onDrawFrame(unused: javax.microedition.khronos.opengles.GL10?) {
        val now = System.nanoTime()
        val dt = if (previousFrameNanos == 0L) 0.016f
        else ((now - previousFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
        previousFrameNanos = now
        elapsedSeconds += dt
        update(dt)

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val yaw = Math.toRadians((player.heading + cameraYawOffset).toDouble())
        val camX = player.x - sin(yaw).toFloat() * 8.5f
        val camZ = player.z + cos(yaw).toFloat() * 8.5f
        Matrix.setLookAtM(
            view, 0,
            camX, 5.2f + cameraPitchOffset * 0.22f, camZ,
            player.x, 1.05f + cameraPitchOffset * 0.1f, player.z,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(viewProjection, 0, projection, 0, view, 0)
        GLES20.glUseProgram(program)
        cubeVertices.position(0)
        GLES20.glEnableVertexAttribArray(positionAttribute)
        GLES20.glVertexAttribPointer(positionAttribute, 3, GLES20.GL_FLOAT, false, 12, cubeVertices)

        drawWorld()
        pedestrians.forEach(::drawPedestrian)
        cars.forEachIndexed { index, car -> drawVehicle(index, car) }
        if (player.vehicleIndex == null) drawPlayer()
    }

    private fun update(dt: Float) {
        if (requestedCharacterChange) {
            requestedCharacterChange = false
            player.character = (player.character + 1) % CHARACTERS.size
        }
        if (requestedAction) {
            requestedAction = false
            if (actionAnimationRemaining <= 0f) {
                val occupied = player.vehicleIndex
                if (occupied != null) {
                    cars[occupied].occupied = false
                    player.vehicleIndex = null
                    player.x -= sin(Math.toRadians(player.heading.toDouble())).toFloat() * 1.6f
                    player.z += cos(Math.toRadians(player.heading.toDouble())).toFloat() * 1.6f
                    actionAnimationRemaining = 0.65f
                    exitCooldownRemaining = 1.1f
                } else {
                    val nearby = GameRules.nearestCar(
                        player.x, player.z, cars.map { CarSpot(it.x, it.z, it.model.title) }, INTERACTION_DISTANCE
                    )
                    if (nearby != null) {
                        player.vehicleIndex = nearby
                        cars[nearby].occupied = true
                        player.x = cars[nearby].x
                        player.z = cars[nearby].z
                        player.heading = cars[nearby].heading
                        actionAnimationRemaining = 0.75f
                    }
                }
            }
        }
        actionAnimationRemaining = (actionAnimationRemaining - dt).coerceAtLeast(0f)
        exitCooldownRemaining = (exitCooldownRemaining - dt).coerceAtLeast(0f)

        val vehicle = player.vehicleIndex?.let(cars::get)
        if (vehicle != null) {
            val steer = joystickX + (if (turnLeft) 1f else 0f) - (if (turnRight) 1f else 0f)
            vehicle.heading += steer.coerceIn(-1f, 1f) * 82f * dt
            val drive = (-joystickY + (if (forward) 1f else 0f) - (if (backward) 1f else 0f))
                .coerceIn(-1f, 1f)
            val speed = if (vehicle.model == VehicleModel.SUV) 15f else 18f
            val direction = Math.toRadians(vehicle.heading.toDouble())
            vehicle.x += sin(direction).toFloat() * drive * speed * dt
            vehicle.z -= cos(direction).toFloat() * drive * speed * dt
            player.x = vehicle.x
            player.z = vehicle.z
            player.heading = vehicle.heading
        } else {
            val turn = joystickX + (if (turnLeft) 1f else 0f) - (if (turnRight) 1f else 0f)
            player.heading += turn.coerceIn(-1f, 1f) * 125f * dt
            val walk = (-joystickY + (if (forward) 1f else 0f) - (if (backward) 1f else 0f))
                .coerceIn(-1f, 1f)
            val direction = Math.toRadians(player.heading.toDouble())
            player.x += sin(direction).toFloat() * walk * 4f * dt
            player.z -= cos(direction).toFloat() * walk * 4f * dt
        }
        player.x = player.x.coerceIn(-145f, 145f)
        player.z = player.z.coerceIn(-145f, 145f)

        val nearbyIndex = if (player.vehicleIndex == null && exitCooldownRemaining <= 0f) {
            GameRules.nearestCar(
                player.x, player.z, cars.map { CarSpot(it.x, it.z, it.model.title) }, INTERACTION_DISTANCE
            )
        } else null
        val interactionLabel = player.vehicleIndex?.let { "EXIT • ${cars[it].model.title}" }
            ?: nearbyIndex?.let { "GET IN • ${cars[it].model.title}" }
        val interactionState = when {
            player.vehicleIndex != null -> -3
            nearbyIndex != null -> nearbyIndex
            else -> -1
        }
        if (interactionState != lastNearbyIndex) {
            lastNearbyIndex = interactionState
            onNearbyCarChanged(interactionLabel)
        }
        val characterName = CHARACTERS[player.character].name
        if (characterName != reportedCharacter) {
            reportedCharacter = characterName
            onCharacterChanged(characterName)
        }
    }

    private fun drawWorld() {
        drawBox(0f, -0.5f, 0f, 320f, 1f, 320f, color(0.20f, 0.43f, 0.27f))
        for (line in -4..4) {
            val pos = line * 38f
            drawBox(pos, -0.12f, 0f, 7f, 0.12f, 310f, color(0.20f, 0.21f, 0.22f))
            drawBox(0f, -0.12f, pos, 310f, 0.12f, 7f, color(0.20f, 0.21f, 0.22f))
            for (dash in -3..3) {
                val segment = dash * 36f
                drawBox(pos, -0.045f, segment, 0.12f, 0.03f, 4f, color(0.89f, 0.77f, 0.38f))
                drawBox(segment, -0.045f, pos, 4f, 0.03f, 0.12f, color(0.89f, 0.77f, 0.38f))
            }
        }
        for (gx in -4..3) for (gz in -4..3) {
            val baseX = gx * 38f + 19f
            val baseZ = gz * 38f + 19f
            val blockSeed = (gx * 17 + gz * 23 + 400).absolute()
            val positions = listOf(
                -9.5f to -9.5f, 9.5f to -9.5f, -9.5f to 9.5f, 9.5f to 9.5f
            )
            positions.forEachIndexed { index, (dx, dz) ->
                val height = 5f + ((blockSeed + index * 13) % 9)
                val width = if (index % 2 == 0) 10f else 11f
                val depth = if (index < 2) 10f else 11f
                val baseY = height / 2f
                val shade = 0.34f + ((blockSeed + index * 7) % 20) / 100f
                drawBox(
                    baseX + dx, baseY, baseZ + dz,
                    width, height, depth,
                    color(shade, shade * 0.98f, shade * 0.92f)
                )
                drawBox(
                    baseX + dx, height + 0.16f, baseZ + dz,
                    width * 0.92f, 0.28f, depth * 0.92f,
                    color(0.75f, 0.47f, 0.27f)
                )
                drawBox(
                    baseX + dx, height * 0.62f, baseZ + dz - depth / 2f - 0.025f,
                    width * 0.68f, 0.62f, 0.06f, color(0.43f, 0.68f, 0.76f)
                )
            }
        }
    }

    private fun drawPedestrian(pedestrian: Pedestrian) {
        val wobble = sin(elapsedSeconds * 1.4f + pedestrian.phase) * 0.8f
        val x = pedestrian.x + wobble
        val z = pedestrian.z + cos(elapsedSeconds * 1.1f + pedestrian.phase) * 0.6f
        drawBox(x, 0.95f, z, 0.58f, 1.05f, 0.4f, pedestrian.outfit)
        drawBox(x, 1.68f, z, 0.42f, 0.42f, 0.42f, color(0.78f, 0.60f, 0.47f))
        val legSwing = sin(elapsedSeconds * 4f + pedestrian.phase) * 0.2f
        drawBox(x - 0.16f, 0.38f + legSwing * 0.25f, z, 0.16f, 0.62f, 0.2f, color(0.15f, 0.18f, 0.24f))
        drawBox(x + 0.16f, 0.38f - legSwing * 0.25f, z, 0.16f, 0.62f, 0.2f, color(0.15f, 0.18f, 0.24f))
    }

    private fun drawPlayer() {
        val character = CHARACTERS[player.character]
        val bob = if (forward || backward) sin(elapsedSeconds * 10f) * 0.035f else 0f
        drawBox(player.x, 1f + bob, player.z, 0.63f, 1.12f, 0.42f, character.shirt)
        drawBox(player.x, 1.78f + bob, player.z, 0.44f, 0.44f, 0.44f, character.skin)
        drawBox(player.x - 0.18f, 0.42f, player.z, 0.17f, 0.66f, 0.22f, character.pants)
        drawBox(player.x + 0.18f, 0.42f, player.z, 0.17f, 0.66f, 0.22f, character.pants)
        drawBox(player.x, 0.06f, player.z - 0.12f, 0.55f, 0.13f, 0.7f, color(0.13f, 0.14f, 0.16f))
    }

    private fun drawVehicle(index: Int, vehicle: Vehicle) {
        val model = vehicle.model
        val direction = Math.toRadians(vehicle.heading.toDouble()).toFloat()
        val forwardX = sin(direction)
        val forwardZ = -cos(direction)
        val sideX = cos(direction)
        val sideZ = sin(direction)
        fun part(
            forwardOffset: Float,
            y: Float,
            sideOffset: Float,
            w: Float,
            h: Float,
            d: Float,
            paint: FloatArray,
            rotation: Float = vehicle.heading
        ) {
            drawBox(
                vehicle.x + forwardX * forwardOffset + sideX * sideOffset,
                y,
                vehicle.z + forwardZ * forwardOffset + sideZ * sideOffset,
                w, h, d, paint, rotation
            )
        }
        val bodyLength = if (model == VehicleModel.PICKUP) 4.2f else 3.8f
        part(0f, 0.68f, 0f, 1.85f, 0.78f, bodyLength, model.paint)
        part(-0.2f, 1.27f, 0f, 1.52f, 0.64f, if (model == VehicleModel.SUV) 2f else 1.8f, model.glass)
        part(bodyLength * 0.37f, 0.61f, 0f, 1.7f, 0.16f, 0.16f, color(0.95f, 0.91f, 0.74f))
        part(-bodyLength * 0.37f, 0.61f, 0f, 1.7f, 0.16f, 0.16f, color(0.82f, 0.22f, 0.18f))
        for (axle in listOf(-bodyLength * 0.3f, bodyLength * 0.3f)) {
            for (side in listOf(-0.99f, 0.99f)) {
                part(axle, 0.37f, side, 0.47f, 0.55f, 0.2f, color(0.09f, 0.10f, 0.12f))
                part(axle, 0.38f, side * 1.12f, 0.23f, 0.24f, 0.08f, color(0.56f, 0.58f, 0.58f))
            }
        }
        if (actionAnimationRemaining > 0f) {
            val swing = 58f * (actionAnimationRemaining / 0.75f).coerceIn(0f, 1f)
            part(
                -0.15f, 0.86f, -1.32f, 0.72f, 0.68f, 0.11f,
                model.paint, vehicle.heading + swing
            )
        }
        when (model) {
            VehicleModel.COUPÉ -> {
                part(-0.2f, 1.63f, 0f, 1.18f, 0.12f, 1.4f, color(0.78f, 0.79f, 0.78f))
            }
            VehicleModel.SUV -> {
                part(-0.45f, 1.66f, 0f, 1.45f, 0.13f, 1.86f, color(0.78f, 0.79f, 0.78f))
                part(-1.6f, 1f, 0f, 0.32f, 0.38f, 0.35f, color(0.81f, 0.82f, 0.81f))
            }
            VehicleModel.PICKUP -> {
                part(-1.28f, 1.05f, 0f, 1.65f, 0.18f, 1.4f, model.paint)
                part(-1.28f, 1.35f, -0.6f, 0.12f, 0.58f, 0.12f, model.paint)
                part(-1.28f, 1.35f, 0.6f, 0.12f, 0.58f, 0.12f, model.paint)
            }
        }
    }

    private fun drawBox(
        x: Float, y: Float, z: Float,
        width: Float, height: Float, depth: Float,
        rgba: FloatArray,
        yawDegrees: Float = 0f
    ) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y, z)
        Matrix.rotateM(model, 0, yawDegrees, 0f, 1f, 0f)
        Matrix.scaleM(model, 0, width, height, depth)
        Matrix.multiplyMM(mvp, 0, viewProjection, 0, model, 0)
        GLES20.glUniformMatrix4fv(mvpUniform, 1, false, mvp, 0)
        GLES20.glUniform4fv(colorUniform, 1, rgba, 0)
        cubeVertices.position(0)
        GLES20.glVertexAttribPointer(positionAttribute, 3, GLES20.GL_FLOAT, false, 12, cubeVertices)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 36)
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        check(compiled[0] != 0) { GLES20.glGetShaderInfoLog(shader) }
        return shader
    }

    private fun color(r: Float, g: Float, b: Float) = floatArrayOf(r, g, b, 1f)

    private fun Int.absolute() = if (this < 0) -this else this

    private data class PlayerState(
        var x: Float = 0f,
        var z: Float = 0f,
        var heading: Float = 0f,
        var character: Int = 0,
        var vehicleIndex: Int? = null
    )

    private data class Vehicle(
        var x: Float,
        var z: Float,
        var heading: Float,
        val model: VehicleModel,
        var occupied: Boolean = false
    )

    private data class Pedestrian(
        val x: Float,
        val z: Float,
        val phase: Float,
        val outfit: FloatArray
    )

    private enum class VehicleModel(
        val title: String,
        val paint: FloatArray,
        val glass: FloatArray
    ) {
        COUPÉ("Sport Coupe", floatArrayOf(0.78f, 0.16f, 0.12f, 1f), floatArrayOf(0.12f, 0.24f, 0.29f, 1f)),
        SUV("City SUV", floatArrayOf(0.12f, 0.34f, 0.67f, 1f), floatArrayOf(0.12f, 0.24f, 0.29f, 1f)),
        PICKUP("Trail Pickup", floatArrayOf(0.84f, 0.59f, 0.13f, 1f), floatArrayOf(0.12f, 0.24f, 0.29f, 1f))
    }

    private data class Character(val name: String, val shirt: FloatArray, val pants: FloatArray, val skin: FloatArray)

    companion object {
        private const val INTERACTION_DISTANCE = 4.2f
        private val CHARACTERS = listOf(
            Character("Mara", floatArrayOf(0.66f, 0.19f, 0.24f, 1f), floatArrayOf(0.17f, 0.2f, 0.31f, 1f), floatArrayOf(0.78f, 0.58f, 0.45f, 1f)),
            Character("Nico", floatArrayOf(0.15f, 0.43f, 0.48f, 1f), floatArrayOf(0.22f, 0.24f, 0.27f, 1f), floatArrayOf(0.62f, 0.42f, 0.31f, 1f))
        )
        private val PERSON_COLORS = listOf(
            floatArrayOf(0.47f, 0.28f, 0.54f, 1f),
            floatArrayOf(0.78f, 0.43f, 0.19f, 1f),
            floatArrayOf(0.18f, 0.42f, 0.51f, 1f),
            floatArrayOf(0.59f, 0.53f, 0.23f, 1f),
            floatArrayOf(0.72f, 0.28f, 0.35f, 1f)
        )
        private val CUBE_TRIANGLES = floatArrayOf(
            -0.5f,-0.5f, 0.5f,  0.5f,-0.5f, 0.5f,  0.5f, 0.5f, 0.5f,
            -0.5f,-0.5f, 0.5f,  0.5f, 0.5f, 0.5f, -0.5f, 0.5f, 0.5f,
             0.5f,-0.5f,-0.5f, -0.5f,-0.5f,-0.5f, -0.5f, 0.5f,-0.5f,
             0.5f,-0.5f,-0.5f, -0.5f, 0.5f,-0.5f,  0.5f, 0.5f,-0.5f,
            -0.5f,-0.5f,-0.5f, -0.5f,-0.5f, 0.5f, -0.5f, 0.5f, 0.5f,
            -0.5f,-0.5f,-0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0.5f,-0.5f,
             0.5f,-0.5f, 0.5f,  0.5f,-0.5f,-0.5f,  0.5f, 0.5f,-0.5f,
             0.5f,-0.5f, 0.5f,  0.5f, 0.5f,-0.5f,  0.5f, 0.5f, 0.5f,
            -0.5f, 0.5f, 0.5f,  0.5f, 0.5f, 0.5f,  0.5f, 0.5f,-0.5f,
            -0.5f, 0.5f, 0.5f,  0.5f, 0.5f,-0.5f, -0.5f, 0.5f,-0.5f,
            -0.5f,-0.5f,-0.5f,  0.5f,-0.5f,-0.5f,  0.5f,-0.5f, 0.5f,
            -0.5f,-0.5f,-0.5f,  0.5f,-0.5f, 0.5f, -0.5f,-0.5f, 0.5f
        )
    }
}
