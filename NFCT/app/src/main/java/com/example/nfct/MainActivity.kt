package com.example.nfct

import android.Manifest
import android.app.ActivityManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.RingtoneManager
import android.media.SoundPool
import android.net.Uri
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.os.Build
import android.os.Bundle
import android.telephony.PhoneStateListener
import android.telephony.SmsManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val VerdeSaludPrincipal = Color(0xFF1B5E20)
val VerdeSaludAccion = Color(0xFF2E7D32)
val VerdeSaludClaro = Color(0xFFE8F5E9)
val RojoAccion = Color(0xFFC62828)
val NegroCreditos = Color(0xFF111111)

data class Contacto(val nombre: String, val numero: String)

enum class ResultadoEscritura {
    EXITO,
    TAG_NO_NDEF,
    TAG_NO_ESCRIBIBLE,
    TAG_MUY_PEQUENA,
    EXCEPCION
}

private val EsquemaColoresApp = lightColorScheme(
    primary = VerdeSaludPrincipal,
    onPrimary = Color.White,
    secondary = VerdeSaludAccion,
    background = VerdeSaludClaro,
    surface = Color.White,
    error = RojoAccion
)

class MainActivity : ComponentActivity() {

    private var nfcAdapter: NfcAdapter? = null
    private var modoEscrituraActivo = false
    private var contactoAGrabar: Contacto? = null
    private var enPrimerPlano = false

    private lateinit var prefs: SharedPreferences

    private var listaContactos = mutableStateOf(listOf<Contacto>())
    private var listaContactosEliminados = mutableStateOf(listOf<Contacto>())
    private var mensajeEstado = mutableStateOf("")
    private var esperandoEtiqueta = mutableStateOf(false)
    private var mostrarDialogoAgregar = mutableStateOf(false)
    private var contactoEditando = mutableStateOf<Contacto?>(null)
    private var mostrarPapelera = mutableStateOf(false)
    private var mostrarHuevoPascua = mutableStateOf(false)
    private var mostrarCreditos = mutableStateOf(false)
    private var mostrarDialogoOtrosCasos = mutableStateOf(false)
    private var detalleOtrosCasos = mutableStateOf("")
    private var mostrarAvisoMenor = mutableStateOf(false)
    private var mensajeAvisoMenor = mutableStateOf("")
    private var mostrarDialogoFatal = mutableStateOf(false)
    private var mostrarDialogoDuplicado = mutableStateOf(false)
    private var detalleDuplicado = mutableStateOf("")

    private var mostrarDialogoEmergencia = mutableStateOf(false)
    private var indiceContactoEmergencia = mutableStateOf(0)
    private var tiempoRestanteCuentaRegresiva = mutableStateOf(3)
    private var cuentaRegresivaEnCurso = mutableStateOf(false)
    private var trabajoEmergencia: Job? = null
    private var trabajoSiguienteAutomatico: Job? = null
    private var temporizadorBotonApagado: Job? = null
    private var contactoPendienteLlamada: Contacto? = null
    private var llamadaEfectuadaEmergencia = false

    private var contactoAEliminar = mutableStateOf<Contacto?>(null)

    private var musicaFondoActivada = mutableStateOf(true)
    private var sensibilidadAplauso = mutableFloatStateOf(22000f)
    private var volumenAlarmaAplauso = mutableFloatStateOf(1.0f)
    private var deteccionCaidasActivada = mutableStateOf(true)
    private var sensibilidadCaida = mutableFloatStateOf(20.0f)
    private var destinoEmergencia = mutableStateOf("CONTACTOS")

    private var mostrarDialogoAjustesGenerales = mutableStateOf(false)
    private var mostrarDialogoCaida = mutableStateOf(false)
    private var tiempoRestanteCaida = mutableIntStateOf(10)
    private var trabajoCuentaRegresivaCaida: Job? = null

    private var sensorManager: SensorManager? = null
    private var acelerometro: Sensor? = null
    private var tiempoUltimaCaidaLibre: Long = 0

    private val oyenteSensorAcelerometro = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event == null || !deteccionCaidasActivada.value || mostrarDialogoEmergencia.value || mostrarDialogoCaida.value) return

            val x = event.values[0]
            val y = event.values[1]
            val z = event.values[2]
            val gVector = Math.sqrt((x * x + y * y + z * z).toDouble())

            val tiempoActual = System.currentTimeMillis()

            val umbralCaidaLibre = if (sensibilidadCaida.floatValue < 25.0f) 5.0 else 3.5
            val umbralImpacto = sensibilidadCaida.floatValue.toDouble()

            if (gVector < umbralCaidaLibre) {
                tiempoUltimaCaidaLibre = tiempoActual
            }

            if (gVector > umbralImpacto && (tiempoActual - tiempoUltimaCaidaLibre) < 2000) {
                tiempoUltimaCaidaLibre = 0
                iniciarCuentaRegresivaCaida()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private fun iniciarCuentaRegresivaCaida() {
        if (mostrarDialogoCaida.value || mostrarDialogoEmergencia.value) return

        trabajoCuentaRegresivaCaida?.cancel()
        mostrarDialogoCaida.value = true
        tiempoRestanteCaida.intValue = 10
        reproducirSonidoUnico(R.raw.caida, "alerta_caida")

        trabajoCuentaRegresivaCaida = lifecycleScope.launch {
            while (tiempoRestanteCaida.intValue > 0) {
                delay(1000)
                tiempoRestanteCaida.intValue -= 1
            }
            detenerSonidoUnico()
            mostrarDialogoCaida.value = false
            iniciarModoEmergencia()
        }
    }

    private fun cancelarCuentaRegresivaCaida() {
        trabajoCuentaRegresivaCaida?.cancel()
        trabajoCuentaRegresivaCaida = null
        detenerSonidoUnico()
        mostrarDialogoCaida.value = false
        mensajeEstado.value = "Alerta de caída cancelada. ¡Qué bueno que te encuentres bien!"
        reanudarTemaSiCorresponde()
    }

    private fun guardarAjusteDeteccionCaidas(activada: Boolean) {
        deteccionCaidasActivada.value = activada
        prefs.edit().putBoolean("pref_deteccion_caidas", activada).apply()
        if (activada) {
            registrarAcelerometro()
        } else {
            desregistrarAcelerometro()
        }
    }

    private fun registrarAcelerometro() {
        if (deteccionCaidasActivada.value) {
            acelerometro?.let {
                sensorManager?.registerListener(oyenteSensorAcelerometro, it, SensorManager.SENSOR_DELAY_GAME)
            }
        }
    }

    private fun desregistrarAcelerometro() {
        sensorManager?.unregisterListener(oyenteSensorAcelerometro)
    }

    private var modoAplausoActivo = mutableStateOf(false)
    private var aplausoDetectado = mutableStateOf(false)
    private var trabajoEscuchaAplauso: Job? = null
    private var reproductorAlarmaAplauso: MediaPlayer? = null

    private fun guardarAjusteMusicaFondo(activada: Boolean) {
        musicaFondoActivada.value = activada
        prefs.edit().putBoolean("pref_musica_fondo", activada).apply()
        if (activada) {
            if (reproductorTema == null) {
                reproductorTema = crearReproductor(R.raw.title_screen, "title_screen")?.apply {
                    isLooping = true
                    setVolume(0.16f, 0.16f)
                }
            }
            if (enPrimerPlano) {
                reproductorTema?.start()
            }
        } else {
            reproductorTema?.pause()
        }
    }

    private fun guardarAjusteSensibilidadAplauso(valor: Float) {
        sensibilidadAplauso.floatValue = valor
        prefs.edit().putFloat("pref_sensibilidad_aplauso", valor).apply()
    }

    private fun guardarAjusteVolumenAlarmaAplauso(valor: Float) {
        volumenAlarmaAplauso.floatValue = valor
        prefs.edit().putFloat("pref_volumen_alarma_aplauso", valor).apply()
    }

    private val solicitarPermisoMicrofono = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { concedido ->
        if (concedido) {
            activarModoAplauso()
        } else {
            mensajeAvisoMenor.value = "Aviso: Se requiere permiso de micrófono para detectar aplausos y encontrar el teléfono."
            mostrarAvisoMenor.value = true
        }
    }

    private fun guardarAjusteSensibilidadCaida(valor: Float) {
        sensibilidadCaida.floatValue = valor
        prefs.edit().putFloat("pref_sensibilidad_caida", valor).apply()
    }

    private fun guardarAjusteDestinoEmergencia(destino: String) {
        destinoEmergencia.value = destino
        prefs.edit().putString("pref_destino_emergencia", destino).apply()
    }

    private fun toggleModoAplauso() {
        if (modoAplausoActivo.value) {
            desactivarModoAplauso()
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                activarModoAplauso()
            } else {
                solicitarPermisoMicrofono.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    private fun activarModoAplauso() {
        modoAplausoActivo.value = true
        mensajeEstado.value = "Encontrar mi telefono. Aplaude fuerte para hacer sonar tu teléfono!"
        iniciarEscuchaAplauso()
    }

    private fun desactivarModoAplauso() {
        modoAplausoActivo.value = false
        detenerEscuchaAplauso()
        detenerAlarmaAplauso()
        mensajeEstado.value = "Encontrar mi telefono: Desactivado"
    }

    private fun iniciarEscuchaAplauso() {
        trabajoEscuchaAplauso?.cancel()
        trabajoEscuchaAplauso = lifecycleScope.launch(Dispatchers.IO) {
            val sampleRate = 44100
            val channelConfig = AudioFormat.CHANNEL_IN_MONO
            val audioFormat = AudioFormat.ENCODING_PCM_16BIT
            val bufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)

            if (bufferSize <= 0) return@launch

            val audioRecord = try {
                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        sampleRate,
                        channelConfig,
                        audioFormat,
                        bufferSize
                    )
                } else null
            } catch (e: Exception) {
                null
            }

            if (audioRecord == null || audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                return@launch
            }

            try {
                audioRecord.startRecording()
                val buffer = ShortArray(bufferSize)

                while (modoAplausoActivo.value) {
                    val read = audioRecord.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        var maxAmplitude = 0
                        for (i in 0 until read) {
                            val absVal = Math.abs(buffer[i].toInt())
                            if (absVal > maxAmplitude) {
                                maxAmplitude = absVal
                            }
                        }

                        val umbral = sensibilidadAplauso.floatValue.toInt()
                        if (maxAmplitude > umbral) {
                            withContext(Dispatchers.Main) {
                                aplausoDetectado.value = true
                                activarAlarmaAplauso()
                            }
                            delay(4000)
                        }
                    }
                    delay(50)
                }
            } catch (e: Exception) {
                // Ignore recording cancellation
            } finally {
                runCatching {
                    audioRecord.stop()
                    audioRecord.release()
                }
            }
        }
    }

    private fun detenerEscuchaAplauso() {
        trabajoEscuchaAplauso?.cancel()
        trabajoEscuchaAplauso = null
    }

    private fun activarAlarmaAplauso() {
        reproductorTema?.pause()
        val vol = volumenAlarmaAplauso.floatValue
        runCatching {
            reproductorAlarmaAplauso?.stop()
            reproductorAlarmaAplauso?.release()

            val uriRingtone = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

            val mp = MediaPlayer().apply {
                setDataSource(applicationContext, uriRingtone)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setVolume(vol, vol)
                isLooping = true
                prepare()
                start()
            }
            reproductorAlarmaAplauso = mp
        }.onFailure {
            reproductorAlarmaAplauso = crearReproductor(R.raw.fatal_error, "alarma_aplauso")?.apply {
                isLooping = true
                setVolume(vol, vol)
                start()
            }
        }
    }

    private fun detenerAlarmaAplauso() {
        runCatching {
            reproductorAlarmaAplauso?.stop()
            reproductorAlarmaAplauso?.release()
            reproductorAlarmaAplauso = null
        }
        aplausoDetectado.value = false
        reanudarTemaSiCorresponde()
    }

    private var volumenArribaPresionado = false
    private var volumenAbajoPresionado = false

    private val solicitarPermisosInicio = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permisos ->
        val llamadaOk = permisos[Manifest.permission.CALL_PHONE] ?: false
        if (!llamadaOk) {
            mensajeAvisoMenor.value = "Aviso: Se requiere el permiso de llamadas para efectuar llamadas de emergencia y desde etiquetas NFC."
            mostrarAvisoMenor.value = true
        }
    }

    private val solicitarPermisoLlamada = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { concedido ->
        val contacto = contactoPendienteLlamada
        if (contacto != null) {
            if (concedido) {
                realizarLlamadaDirecta(contacto.numero)
            } else {
                realizarLlamadaDialer(contacto.numero)
            }
        }
        contactoPendienteLlamada = null
    }

    private lateinit var soundPool: SoundPool
    private var idSonidoClick: Int = 0
    private var idSonidoAlterno: Int = 0
    private var reproductorTema: MediaPlayer? = null
    private var reproductorHuevoPascua: MediaPlayer? = null
    private var reproductorCreditos: MediaPlayer? = null
    private var reproductorUnicoActivo: MediaPlayer? = null

    private var mostrarBurbuja911 = mutableStateOf(false)
    private var progreso911Float = mutableFloatStateOf(0f)
    private var trabajoBurbuja911: Job? = null

    private fun iniciarConteoBurbuja911() {
        trabajoBurbuja911?.cancel()
        mostrarBurbuja911.value = true
        progreso911Float.floatValue = 0f

        trabajoBurbuja911 = lifecycleScope.launch {
            val pasos = 30
            for (i in 1..pasos) {
                delay(100)
                progreso911Float.floatValue = i / pasos.toFloat()
            }
            mostrarBurbuja911.value = false
            trabajoBurbuja911 = null

            ejecutarPruebaBurbuja911Completada()
        }
    }

    private fun cancelarConteoBurbuja911() {
        if (mostrarBurbuja911.value || trabajoBurbuja911 != null) {
            trabajoBurbuja911?.cancel()
            trabajoBurbuja911 = null
            mostrarBurbuja911.value = false
            progreso911Float.floatValue = 0f
            mensajeEstado.value = "Conteo 911 cancelado (se soltaron los botones de volumen)."
        }
    }

    private fun ejecutarPruebaBurbuja911Completada() {
        mensajeEstado.value = "PRUEBA 911: ¡Conteo de 3s completado con éxito! (Llamada al 911 desactivada en modo prueba)"
        reproducirSonidoUnico(R.raw.successful, "prueba_911")
        enviarUbicacionYSMSEmergencia(listaContactos.value)
    }

    private var ultimoTiempoVolumenArriba: Long = 0
    private var ultimoTiempoVolumenAbajo: Long = 0
    private var trabajoCancelacionTolerancia911: Job? = null

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val ahora = System.currentTimeMillis()
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            volumenArribaPresionado = true
            ultimoTiempoVolumenArriba = ahora
        }
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            volumenAbajoPresionado = true
            ultimoTiempoVolumenAbajo = ahora
        }

        val desfaseBoton = Math.abs(ultimoTiempoVolumenArriba - ultimoTiempoVolumenAbajo)
        if ((volumenArribaPresionado && volumenAbajoPresionado) || (desfaseBoton < 1000 && ultimoTiempoVolumenArriba > 0 && ultimoTiempoVolumenAbajo > 0)) {
            trabajoCancelacionTolerancia911?.cancel()
            trabajoCancelacionTolerancia911 = null
            if (!mostrarBurbuja911.value && trabajoBurbuja911 == null) {
                iniciarConteoBurbuja911()
            }
            return true
        }

        if (keyCode == KeyEvent.KEYCODE_POWER ||
            keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            keyCode == KeyEvent.KEYCODE_VOLUME_UP
        ) {
            if (event?.repeatCount == 0 && temporizadorBotonApagado == null) {
                temporizadorBotonApagado = lifecycleScope.launch {
                    delay(3000)
                    iniciarModoEmergencia()
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            volumenArribaPresionado = false
            programarCancelacionConTolerancia911()
        }
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            volumenAbajoPresionado = false
            programarCancelacionConTolerancia911()
        }

        if (keyCode == KeyEvent.KEYCODE_POWER ||
            keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            keyCode == KeyEvent.KEYCODE_VOLUME_UP
        ) {
            temporizadorBotonApagado?.cancel()
            temporizadorBotonApagado = null
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun programarCancelacionConTolerancia911() {
        trabajoCancelacionTolerancia911?.cancel()
        trabajoCancelacionTolerancia911 = lifecycleScope.launch {
            delay(800)
            if (!volumenArribaPresionado && !volumenAbajoPresionado) {
                cancelarConteoBurbuja911()
            }
        }
    }

    private fun ejecutarLlamada911Emergencia() {
        temporizadorBotonApagado?.cancel()
        temporizadorBotonApagado = null
        mensajeEstado.value = "¡LLAMANDO AL 911 DE EMERGENCIA!"
        reproducirSonidoUnico(R.raw.fatal_error, "fatal_error")
        enviarUbicacionYSMSEmergencia(listaContactos.value)
        realizarLlamadaDirecta("911")
    }

    private var callStateListenerRegistrado = false
    private var estadoLlamadaPrevio = TelephonyManager.CALL_STATE_IDLE

    private fun registrarEscuchadorEstadoLlamada() {
        if (callStateListenerRegistrado) return
        val telephonyManager = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                runCatching {
                    telephonyManager.registerTelephonyCallback(
                        mainExecutor,
                        object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                            override fun onCallStateChanged(state: Int) {
                                procesarCambioEstadoLlamada(state)
                            }
                        }
                    )
                    callStateListenerRegistrado = true
                }
            }
        } else {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                runCatching {
                    @Suppress("DEPRECATION")
                    telephonyManager.listen(object : PhoneStateListener() {
                        @Suppress("OVERRIDE_DEPRECATION")
                        override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                            procesarCambioEstadoLlamada(state)
                        }
                    }, PhoneStateListener.LISTEN_CALL_STATE)
                    callStateListenerRegistrado = true
                }
            }
        }
    }

    private fun procesarCambioEstadoLlamada(nuevoEstado: Int) {
        if ((estadoLlamadaPrevio == TelephonyManager.CALL_STATE_OFFHOOK || estadoLlamadaPrevio == TelephonyManager.CALL_STATE_RINGING) &&
            nuevoEstado == TelephonyManager.CALL_STATE_IDLE
        ) {
            if (mostrarDialogoEmergencia.value && llamadaEfectuadaEmergencia) {
                llamadaEfectuadaEmergencia = false
                lifecycleScope.launch {
                    delay(1500)
                    if (mostrarDialogoEmergencia.value && indiceContactoEmergencia.value < listaContactos.value.size - 1) {
                        avanzarSiguienteContactoEmergencia()
                    }
                }
            }
        }
        estadoLlamadaPrevio = nuevoEstado
    }

    private fun iniciarModoEmergencia() {
        temporizadorBotonApagado?.cancel()
        temporizadorBotonApagado = null

        registrarEscuchadorEstadoLlamada()

        if (listaContactos.value.isEmpty()) {
            mensajeEstado.value = "Emergencia: No hay contactos guardados. Llamando al 911..."
            reproducirSonidoUnico(R.raw.fatal_error, "fatal_error")
            realizarLlamadaDirecta("911")
            return
        }

        enviarUbicacionYSMSEmergencia(listaContactos.value)

        mostrarDialogoEmergencia.value = true
        indiceContactoEmergencia.value = 0
        iniciarCuentaRegresivaParaLlamar()
    }

    private fun enviarUbicacionYSMSEmergencia(contactos: List<Contacto>) {
        if (contactos.isEmpty()) return

        lifecycleScope.launch {
            val textoUbicacion = obtenerTextoUbicacionActual()
            val mensaje = "¡ALERTA DE EMERGENCIA SOS! Necesito ayuda urgente. Mi ubicación actual es: $textoUbicacion"

            if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
                val smsManager = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    getSystemService(SmsManager::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault()
                }

                contactos.forEach { contacto ->
                    runCatching {
                        smsManager.sendTextMessage(contacto.numero, null, mensaje, null, null)
                    }
                }
            }

            enviarUbicacionWhatsAppEmergencia(contactos, mensaje)
        }
    }

    private fun enviarUbicacionWhatsAppEmergencia(contactos: List<Contacto>, mensaje: String) {
        if (contactos.isEmpty()) return
        val primerContacto = contactos.firstOrNull() ?: return
        val numeroLimpio = primerContacto.numero.filter { it.isDigit() || it == '+' }

        runCatching {
            val mensajeEncoded = Uri.encode(mensaje)
            val uriWa = Uri.parse("https://api.whatsapp.com/send?phone=$numeroLimpio&text=$mensajeEncoded")
            val intentWa = Intent(Intent.ACTION_VIEW, uriWa)
            intentWa.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intentWa)
        }
    }

    private fun obtenerTextoUbicacionActual(): String {
        val permisoFine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val permisoCoarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        if (!permisoFine && !permisoCoarse) {
            return "(Permiso de ubicación no otorgado)"
        }

        return try {
            val locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val gpsLoc = runCatching { locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull()
            val networkLoc = runCatching { locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull()

            val loc = gpsLoc ?: networkLoc
            if (loc != null) {
                "https://maps.google.com/?q=${loc.latitude},${loc.longitude}"
            } else {
                "(Ubicación no disponible en este momento)"
            }
        } catch (e: Exception) {
            "(Error al obtener ubicación)"
        }
    }

    private fun iniciarCuentaRegresivaParaLlamar() {
        trabajoEmergencia?.cancel()
        trabajoSiguienteAutomatico?.cancel()
        tiempoRestanteCuentaRegresiva.value = 3
        cuentaRegresivaEnCurso.value = true

        trabajoEmergencia = lifecycleScope.launch {
            while (tiempoRestanteCuentaRegresiva.value > 0) {
                delay(1000)
                tiempoRestanteCuentaRegresiva.value -= 1
            }
            cuentaRegresivaEnCurso.value = false
            ejecutarLlamadaContactoActual()
        }
    }

    private fun ejecutarLlamadaContactoActual() {
        val lista = listaContactos.value
        val idx = indiceContactoEmergencia.value
        if (idx < lista.size) {
            val contacto = lista[idx]
            llamadaEfectuadaEmergencia = true
            iniciarLlamadaContacto(contacto)

            // Si no contesta tras 18 segundos, se llama automáticamente al siguiente contacto
            trabajoSiguienteAutomatico?.cancel()
            trabajoSiguienteAutomatico = lifecycleScope.launch {
                delay(18000)
                if (mostrarDialogoEmergencia.value && indiceContactoEmergencia.value < listaContactos.value.size - 1) {
                    avanzarSiguienteContactoEmergencia()
                }
            }
        }
    }

    private fun avanzarSiguienteContactoEmergencia() {
        trabajoEmergencia?.cancel()
        trabajoSiguienteAutomatico?.cancel()
        val siguienteIdx = indiceContactoEmergencia.value + 1
        if (siguienteIdx < listaContactos.value.size) {
            indiceContactoEmergencia.value = siguienteIdx
            iniciarCuentaRegresivaParaLlamar()
        } else {
            indiceContactoEmergencia.value = siguienteIdx
            cuentaRegresivaEnCurso.value = false
        }
    }

    private fun cancelarModoEmergencia() {
        trabajoEmergencia?.cancel()
        trabajoSiguienteAutomatico?.cancel()
        trabajoEmergencia = null
        trabajoSiguienteAutomatico = null
        mostrarDialogoEmergencia.value = false
        cuentaRegresivaEnCurso.value = false
        llamadaEfectuadaEmergencia = false
    }

    private fun iniciarLlamadaContacto(contacto: Contacto) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            realizarLlamadaDirecta(contacto.numero)
        } else {
            contactoPendienteLlamada = contacto
            solicitarPermisoLlamada.launch(Manifest.permission.CALL_PHONE)
        }
    }

    private fun realizarLlamadaDirecta(numero: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$numero"))
            startActivity(intent)
        }.onFailure {
            realizarLlamadaDialer(numero)
        }
    }

    private fun realizarLlamadaDialer(numero: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$numero"))
            startActivity(intent)
        }
    }

    private fun enviarMensajeContacto(contacto: Contacto) {
        val numero = contacto.numero
        val intentSms = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$numero"))
        intentSms.putExtra("sms_body", "Hola ${contacto.nombre}, te contacto desde la app.")

        runCatching {
            startActivity(intentSms)
        }.onFailure {
            abrirWhatsAppContacto(contacto)
        }
    }

    private fun abrirWhatsAppContacto(contacto: Contacto) {
        val numeroLimpio = contacto.numero.filter { it.isDigit() || it == '+' }
        val uriWa = Uri.parse("https://api.whatsapp.com/send?phone=$numeroLimpio")
        val intentWa = Intent(Intent.ACTION_VIEW, uriWa)
        runCatching {
            startActivity(intentWa)
        }.onFailure {
            mensajeAvisoMenor.value = "Aviso: No se pudo abrir ni Mensajes ni WhatsApp para ${contacto.nombre}."
            mostrarAvisoMenor.value = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        windowInsetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        windowInsetsController.hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())

        solicitarPermisosInicio.launch(
            arrayOf(
                Manifest.permission.CALL_PHONE,
                Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.SEND_SMS,
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.RECORD_AUDIO
            )
        )

        prefs = getSharedPreferences("nfct_prefs", Context.MODE_PRIVATE)
        musicaFondoActivada.value = prefs.getBoolean("pref_musica_fondo", true)
        sensibilidadAplauso.floatValue = prefs.getFloat("pref_sensibilidad_aplauso", 22000f)
        volumenAlarmaAplauso.floatValue = prefs.getFloat("pref_volumen_alarma_aplauso", 1.0f)
        deteccionCaidasActivada.value = prefs.getBoolean("pref_deteccion_caidas", true)

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        acelerometro = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        registrarAcelerometro()

        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        listaContactos.value = cargarLista("contactos")
        listaContactosEliminados.value = cargarLista("contactos_eliminados")

        runCatching {
            val iconoTarea = BitmapFactory.decodeResource(resources, R.drawable.miniatura)
            setTaskDescription(ActivityManager.TaskDescription("Mis Contactos", iconoTarea))
        }

        val atributosAudio = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(atributosAudio).build()
        idSonidoClick = soundPool.load(this, R.raw.click, 1)
        idSonidoAlterno = soundPool.load(this, R.raw.minecraft_click, 1)

        reproductorTema = crearReproductor(R.raw.title_screen, "title_screen")?.apply {
            isLooping = true
            setVolume(0.16f, 0.16f)
            if (!musicaFondoActivada.value) {
                pause()
            }
        }

        if (nfcAdapter == null) {
            mensajeEstado.value = "Fallo\nEste celular no cuenta NFC :("
            mostrarDialogoFatal.value = true
            reproducirSonidoUnico(R.raw.fatal_error, "fatal_error")
        }

        setContent {
            MaterialTheme(colorScheme = EsquemaColoresApp) {
                PantallaPrincipal(
                    contactos = listaContactos.value,
                    contactosEliminados = listaContactosEliminados.value,
                    estado = mensajeEstado.value,
                    autoLimpiarEstado = !esperandoEtiqueta.value,
                    contactoAEliminar = contactoAEliminar.value,
                    onSolicitarEliminarContacto = { contacto -> contactoAEliminar.value = contacto },
                    onConfirmarEliminarContacto = { contacto ->
                        eliminarContacto(contacto)
                        contactoAEliminar.value = null
                    },
                    onCancelarEliminarContacto = { contactoAEliminar.value = null },
                    onMensajeContactoClick = { contacto -> enviarMensajeContacto(contacto) },
                    modoAplausoActivo = modoAplausoActivo.value,
                    aplausoDetectado = aplausoDetectado.value,
                    mostrarBurbuja911 = mostrarBurbuja911.value,
                    progreso911 = progreso911Float.floatValue,
                    onCancelarBurbuja911 = { cancelarConteoBurbuja911() },
                    onToggleModoAplauso = { toggleModoAplauso() },
                    onDetenerAlarmaAplauso = { detenerAlarmaAplauso() },
                    musicaFondoActivada = musicaFondoActivada.value,
                    sensibilidadAplauso = sensibilidadAplauso.floatValue,
                    volumenAlarmaAplauso = volumenAlarmaAplauso.floatValue,
                    deteccionCaidasActivada = deteccionCaidasActivada.value,
                    sensibilidadCaida = sensibilidadCaida.floatValue,
                    destinoEmergencia = destinoEmergencia.value,
                    mostrarDialogoCaida = mostrarDialogoCaida.value,
                    tiempoRestanteCaida = tiempoRestanteCaida.intValue,
                    onCancelarCaida = { cancelarCuentaRegresivaCaida() },
                    onCambiarDeteccionCaidas = { activada -> guardarAjusteDeteccionCaidas(activada) },
                    onCambiarSensibilidadCaida = { valor -> guardarAjusteSensibilidadCaida(valor) },
                    onCambiarDestinoEmergencia = { destino -> guardarAjusteDestinoEmergencia(destino) },
                    mostrarDialogoAjustesGenerales = mostrarDialogoAjustesGenerales.value,
                    onAbrirAjustesGenerales = { mostrarDialogoAjustesGenerales.value = true },
                    onCerrarAjustesGenerales = { mostrarDialogoAjustesGenerales.value = false },
                    onCambiarMusicaFondo = { activada -> guardarAjusteMusicaFondo(activada) },
                    onCambiarSensibilidadAplauso = { valor -> guardarAjusteSensibilidadAplauso(valor) },
                    onCambiarVolumenAlarmaAplauso = { valor -> guardarAjusteVolumenAlarmaAplauso(valor) },
                    mostrarDialogoAgregar = mostrarDialogoAgregar.value,
                    contactoEditando = contactoEditando.value,
                    mostrarPapelera = mostrarPapelera.value,
                    mostrarDialogoEmergencia = mostrarDialogoEmergencia.value,
                    indiceContactoEmergencia = indiceContactoEmergencia.value,
                    tiempoRestanteEmergencia = tiempoRestanteCuentaRegresiva.value,
                    cuentaRegresivaEmergenciaActiva = cuentaRegresivaEnCurso.value,
                    onIniciarEmergencia = { iniciarModoEmergencia() },
                    onLlamarContactoActualEmergencia = { ejecutarLlamadaContactoActual() },
                    onSiguienteContactoEmergencia = { avanzarSiguienteContactoEmergencia() },
                    onCancelarEmergencia = { cancelarModoEmergencia() },
                    onAbrirPapelera = { mostrarPapelera.value = true },
                    onCerrarPapelera = { mostrarPapelera.value = false },
                    onLimpiarEstado = { mensajeEstado.value = "" },
                    onAgregarClick = { mostrarDialogoAgregar.value = true },
                    onCerrarDialogoAgregar = { mostrarDialogoAgregar.value = false },
                    onGuardarNuevoContacto = { nombre, numero ->
                        agregarContacto(nombre, numero)
                        mostrarDialogoAgregar.value = false
                    },
                    onEditarClick = { contacto -> contactoEditando.value = contacto },
                    onCerrarDialogoEditar = { contactoEditando.value = null },
                    onGuardarEdicion = { original, nombre, numero ->
                        modificarContacto(original, nombre, numero)
                        contactoEditando.value = null
                    },
                    onRestaurarContacto = { contacto -> restaurarContacto(contacto) },
                    onVaciarPapelera = { vaciarPapelera() },
                    onGrabarClick = { contacto -> activarModoEscritura(contacto) },
                    mostrarHuevoPascua = mostrarHuevoPascua.value,
                    onCerrarHuevoPascua = {
                        mostrarHuevoPascua.value = false
                        detenerSonidoHuevoPascua()
                    },
                    mostrarCreditos = mostrarCreditos.value,
                    onAbrirCreditos = {
                        reproductorTema?.pause()
                        iniciarSonidoCreditos()
                        mostrarCreditos.value = true
                    },
                    onCerrarCreditos = {
                        mostrarCreditos.value = false
                        detenerSonidoCreditos()
                        reanudarTemaSiCorresponde()
                    },
                    mostrarDialogoOtrosCasos = mostrarDialogoOtrosCasos.value,
                    detalleOtrosCasos = detalleOtrosCasos.value,
                    onCerrarOtrosCasos = { mostrarDialogoOtrosCasos.value = false },
                    mostrarAvisoMenor = mostrarAvisoMenor.value,
                    mensajeAvisoMenor = mensajeAvisoMenor.value,
                    onCerrarAvisoMenor = { mostrarAvisoMenor.value = false },
                    mostrarDialogoFatal = mostrarDialogoFatal.value,
                    onContinuarFatal = { mostrarDialogoFatal.value = false },
                    onSalirFatal = { finishAndRemoveTask() },
                    mostrarDialogoDuplicado = mostrarDialogoDuplicado.value,
                    detalleDuplicado = detalleDuplicado.value,
                    onCerrarDuplicado = { mostrarDialogoDuplicado.value = false },
                    onSonidoClick = { reproducirSonidoClick() },
                    onSonidoAlterno = { reproducirSonidoAlterno() }
                )
            }
        }
    }

    private fun cargarLista(clave: String): List<Contacto> {
        val guardado = prefs.getString(clave, "") ?: ""
        if (guardado.isBlank()) return emptyList()
        return guardado.split(";;").mapNotNull {
            val partes = it.split("::")
            if (partes.size == 2) Contacto(partes[0], partes[1]) else null
        }
    }

    private fun guardarLista(clave: String, lista: List<Contacto>) {
        val texto = lista.joinToString(";;") { "${it.nombre}::${it.numero}" }
        prefs.edit().putString(clave, texto).apply()
    }

    private fun agregarContacto(nombre: String, numero: String) {
        val nueva = listaContactos.value + Contacto(nombre, numero)
        listaContactos.value = nueva
        guardarLista("contactos", nueva)
        comprobarHuevoPascua(nombre, numero)
        comprobarDuplicados(nueva)
    }

    private fun eliminarContacto(contacto: Contacto) {
        val nuevaContactos = listaContactos.value.filter { it != contacto }
        val nuevaEliminados = listaContactosEliminados.value + contacto
        listaContactos.value = nuevaContactos
        listaContactosEliminados.value = nuevaEliminados
        guardarLista("contactos", nuevaContactos)
        guardarLista("contactos_eliminados", nuevaEliminados)
    }

    private fun restaurarContacto(contacto: Contacto) {
        val nuevaEliminados = listaContactosEliminados.value.filter { it != contacto }
        val nuevaContactos = listaContactos.value + contacto
        listaContactosEliminados.value = nuevaEliminados
        listaContactos.value = nuevaContactos
        guardarLista("contactos", nuevaContactos)
        guardarLista("contactos_eliminados", nuevaEliminados)
        comprobarDuplicados(nuevaContactos)
    }

    private fun vaciarPapelera() {
        listaContactosEliminados.value = emptyList()
        guardarLista("contactos_eliminados", emptyList())
    }

    private fun modificarContacto(original: Contacto, nuevoNombre: String, nuevoNumero: String) {
        val nueva = listaContactos.value.map {
            if (it == original) Contacto(nuevoNombre, nuevoNumero) else it
        }
        listaContactos.value = nueva
        guardarLista("contactos", nueva)
        comprobarHuevoPascua(nuevoNombre, nuevoNumero)
        comprobarDuplicados(nueva)
    }

    private fun comprobarHuevoPascua(nombre: String, numero: String) {
        if (nombre.trim().equals("Kirk", ignoreCase = true) && numero.trim() == "+69") {
            mostrarHuevoPascua.value = true
            iniciarSonidoHuevoPascua()
        }
    }

    private fun comprobarDuplicados(lista: List<Contacto>) {
        val nombresRepetidos = lista.map { it.nombre.trim().lowercase() }
            .groupingBy { it }.eachCount().filter { it.value > 1 }.keys
        val numerosRepetidos = lista.map { it.numero.trim() }
            .groupingBy { it }.eachCount().filter { it.value > 1 }.keys

        if (nombresRepetidos.isNotEmpty() || numerosRepetidos.isNotEmpty()) {
            val partes = mutableListOf<String>()
            if (nombresRepetidos.isNotEmpty()) {
                partes.add("Nombres repetidos: ${nombresRepetidos.joinToString(", ")}")
            }
            if (numerosRepetidos.isNotEmpty()) {
                partes.add("Números repetidos: ${numerosRepetidos.joinToString(", ")}")
            }
            detalleDuplicado.value = partes.joinToString("\n")
            reproducirSonidoUnico(R.raw.fallo_nfc_inactivo, "fallo_nfc_inactivo") {
                mostrarDialogoDuplicado.value = true
            }
        }
    }

    fun reproducirSonidoClick() {
        soundPool.play(idSonidoClick, 0.85f, 0.85f, 0, 0, 1f)
    }

    fun reproducirSonidoAlterno() {
        soundPool.play(idSonidoAlterno, 0.85f, 0.85f, 0, 0, 1f)
    }

    private fun crearReproductor(resId: Int, etiqueta: String): MediaPlayer? {
        val mp = MediaPlayer.create(this, resId)
        if (mp == null) {
            mensajeAvisoMenor.value = "Aviso menor\nNo se pudo cargar el audio: $etiqueta"
            mostrarAvisoMenor.value = true
        }
        return mp
    }

    private fun reanudarTemaSiCorresponde() {
        if (musicaFondoActivada.value && enPrimerPlano && reproductorHuevoPascua == null && reproductorCreditos == null && reproductorUnicoActivo == null && reproductorAlarmaAplauso == null) {
            if (reproductorTema?.isPlaying == false) {
                reproductorTema?.start()
            }
        } else {
            if (reproductorTema?.isPlaying == true) {
                reproductorTema?.pause()
            }
        }
    }

    private fun detenerSonidoUnico() {
        runCatching {
            reproductorUnicoActivo?.stop()
            reproductorUnicoActivo?.release()
        }
        reproductorUnicoActivo = null
    }

    private fun reproducirSonidoUnico(resId: Int, etiqueta: String, alTerminar: (() -> Unit)? = null) {
        reproductorTema?.pause()
        detenerSonidoUnico()
        val mp = crearReproductor(resId, etiqueta)
        if (mp == null) {
            reanudarTemaSiCorresponde()
            alTerminar?.invoke()
            return
        }
        reproductorUnicoActivo = mp
        mp.setVolume(0.8f, 0.8f)
        mp.setOnCompletionListener {
            it.release()
            if (reproductorUnicoActivo == it) {
                reproductorUnicoActivo = null
            }
            reanudarTemaSiCorresponde()
            alTerminar?.invoke()
        }
        mp.start()
    }

    private fun iniciarSonidoHuevoPascua() {
        reproductorTema?.pause()
        reproductorHuevoPascua?.release()
        reproductorHuevoPascua = crearReproductor(R.raw.kirk_lyrics, "kirk_lyrics")?.apply {
            setVolume(0.3f, 0.3f)
            setOnCompletionListener {
                it.release()
                reproductorHuevoPascua = null
                reanudarTemaSiCorresponde()
            }
            start()
        }
    }

    private fun detenerSonidoHuevoPascua() {
        reproductorHuevoPascua?.stop()
        reproductorHuevoPascua?.release()
        reproductorHuevoPascua = null
        reanudarTemaSiCorresponde()
    }

    private fun iniciarSonidoCreditos() {
        reproductorCreditos?.release()
        reproductorCreditos = crearReproductor(R.raw.credits, "credits")?.apply {
            isLooping = true
            setVolume(0.18f, 0.18f)
            start()
        }
    }

    private fun detenerSonidoCreditos() {
        reproductorCreditos?.stop()
        reproductorCreditos?.release()
        reproductorCreditos = null
    }

    private fun activarModoEscritura(contacto: Contacto) {
        if (nfcAdapter == null || nfcAdapter?.isEnabled == false) {
            mensajeEstado.value = "Activa el NFC en tus Ajustes y vuelve a intentar!"
            reproducirSonidoUnico(R.raw.fallo_nfc_inactivo, "fallo_nfc_inactivo")
            return
        }
        contactoAGrabar = contacto
        modoEscrituraActivo = true
        esperandoEtiqueta.value = true
        mensajeEstado.value = "Acerca una etiqueta NFC para grabar a ${contacto.nombre}..."
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)

        val tag: Tag? = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
        if (tag == null) {
            if (modoEscrituraActivo) {
                mensajeEstado.value = "No se detectó una etiqueta válida"
                esperandoEtiqueta.value = false
                reproducirSonidoUnico(R.raw.fallo_etiqueta_no_valida, "fallo_etiqueta_no_valida")
                modoEscrituraActivo = false
                contactoAGrabar = null
            }
            return
        }

        if (modoEscrituraActivo) {
            val contacto = contactoAGrabar
            if (contacto != null) {
                val resultado = escribirNumeroEnTag(tag, contacto.numero)
                esperandoEtiqueta.value = false
                if (resultado == ResultadoEscritura.EXITO) {
                    mensajeEstado.value = "Etiqueta grabada para ${contacto.nombre}!"
                    reproducirSonidoUnico(R.raw.successful, "successful")
                } else {
                    mensajeEstado.value = "Error al grabar!\nPrueba con otra etiqueta"
                    detalleOtrosCasos.value = when (resultado) {
                        ResultadoEscritura.TAG_NO_NDEF -> "Esta etiqueta no es compatible con NDEF"
                        ResultadoEscritura.TAG_NO_ESCRIBIBLE -> "Esta etiqueta está bloqueada o no permite escritura"
                        ResultadoEscritura.TAG_MUY_PEQUENA -> "Esta etiqueta no tiene suficiente memoria para el mensaje"
                        ResultadoEscritura.EXCEPCION -> "Ocurrió un error inesperado al comunicarse con la etiqueta"
                        else -> ""
                    }
                    reproducirSonidoUnico(R.raw.fallo_etiqueta_no_valida, "fallo_etiqueta_no_valida") {
                        mostrarDialogoOtrosCasos.value = true
                        reproducirSonidoUnico(R.raw.other_cases, "other_cases")
                    }
                }
            }
            modoEscrituraActivo = false
            contactoAGrabar = null
        } else {
            val numero = leerNumeroDeTag(tag)
            if (!numero.isNullOrBlank()) {
                if (numero.equals("sos", ignoreCase = true) || numero.contains("sos", ignoreCase = true)) {
                    mensajeEstado.value = "NFC de Emergencia detectado!"
                    reproducirSonidoUnico(R.raw.successful, "successful")
                    iniciarModoEmergencia()
                } else {
                    mensajeEstado.value = "¡Etiqueta NFC leída! Llamando a $numero..."
                    reproducirSonidoUnico(R.raw.successful, "successful")
                    iniciarLlamadaContacto(Contacto("Etiqueta NFC", numero))
                }
            } else {
                mensajeEstado.value = "Etiqueta leída pero no contiene ningún número de teléfono"
                reproducirSonidoUnico(R.raw.fallo_etiqueta_no_valida, "fallo_etiqueta_no_valida")
            }
        }
    }

    private fun leerNumeroDeTag(tag: Tag): String? {
        return try {
            val ndef = Ndef.get(tag)
            if (ndef != null) {
                ndef.connect()
                val message = ndef.ndefMessage
                ndef.close()
                if (message != null) {
                    for (record in message.records) {
                        val uri = record.toUri()
                        if (uri != null && uri.scheme == "tel") {
                            return uri.schemeSpecificPart
                        }
                        val texto = String(record.payload)
                        if (texto.contains("tel:")) {
                            return texto.substringAfter("tel:").trim()
                        }
                        val digitos = texto.filter { it.isDigit() || it == '+' }
                        if (digitos.length >= 3) {
                            return digitos
                        }
                    }
                }
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    private fun escribirNumeroEnTag(tag: Tag, numero: String): ResultadoEscritura {
        return try {
            val record = NdefRecord.createUri("tel:$numero")
            val message = NdefMessage(arrayOf(record))
            val ndef = Ndef.get(tag)
            if (ndef == null) {
                ResultadoEscritura.TAG_NO_NDEF
            } else {
                ndef.connect()
                if (!ndef.isWritable) {
                    ndef.close()
                    ResultadoEscritura.TAG_NO_ESCRIBIBLE
                } else if (ndef.maxSize < message.toByteArray().size) {
                    ndef.close()
                    ResultadoEscritura.TAG_MUY_PEQUENA
                } else {
                    ndef.writeNdefMessage(message)
                    ndef.close()
                    ResultadoEscritura.EXITO
                }
            }
        } catch (e: Exception) {
            ResultadoEscritura.EXCEPCION
        }
    }

    override fun onResume() {
        super.onResume()
        enPrimerPlano = true
        registrarAcelerometro()
        val pendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_MUTABLE
        )
        val filter = IntentFilter(NfcAdapter.ACTION_TAG_DISCOVERED)
        nfcAdapter?.enableForegroundDispatch(this, pendingIntent, arrayOf(filter), null)
        reanudarTemaSiCorresponde()
    }

    override fun onPause() {
        super.onPause()
        enPrimerPlano = false
        desregistrarAcelerometro()
        nfcAdapter?.disableForegroundDispatch(this)
        reproductorTema?.pause()
        detenerSonidoHuevoPascua()
        detenerSonidoCreditos()
    }

    override fun onStop() {
        super.onStop()
        reproductorTema?.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        reproductorTema?.release()
        detenerSonidoHuevoPascua()
        detenerSonidoCreditos()
        soundPool.release()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaPrincipal(
    contactos: List<Contacto>,
    contactosEliminados: List<Contacto>,
    estado: String,
    autoLimpiarEstado: Boolean,
    contactoAEliminar: Contacto?,
    onSolicitarEliminarContacto: (Contacto) -> Unit,
    onConfirmarEliminarContacto: (Contacto) -> Unit,
    onCancelarEliminarContacto: () -> Unit,
    onMensajeContactoClick: (Contacto) -> Unit,
    modoAplausoActivo: Boolean,
    aplausoDetectado: Boolean,
    mostrarBurbuja911: Boolean,
    progreso911: Float,
    onCancelarBurbuja911: () -> Unit,
    onToggleModoAplauso: () -> Unit,
    onDetenerAlarmaAplauso: () -> Unit,
    musicaFondoActivada: Boolean,
    sensibilidadAplauso: Float,
    volumenAlarmaAplauso: Float,
    deteccionCaidasActivada: Boolean,
    sensibilidadCaida: Float,
    destinoEmergencia: String,
    mostrarDialogoCaida: Boolean,
    tiempoRestanteCaida: Int,
    onCancelarCaida: () -> Unit,
    onCambiarDeteccionCaidas: (Boolean) -> Unit,
    onCambiarSensibilidadCaida: (Float) -> Unit,
    onCambiarDestinoEmergencia: (String) -> Unit,
    mostrarDialogoAjustesGenerales: Boolean,
    onAbrirAjustesGenerales: () -> Unit,
    onCerrarAjustesGenerales: () -> Unit,
    onCambiarMusicaFondo: (Boolean) -> Unit,
    onCambiarSensibilidadAplauso: (Float) -> Unit,
    onCambiarVolumenAlarmaAplauso: (Float) -> Unit,
    mostrarDialogoAgregar: Boolean,
    contactoEditando: Contacto?,
    mostrarPapelera: Boolean,
    mostrarDialogoEmergencia: Boolean,
    indiceContactoEmergencia: Int,
    tiempoRestanteEmergencia: Int,
    cuentaRegresivaEmergenciaActiva: Boolean,
    onIniciarEmergencia: () -> Unit,
    onLlamarContactoActualEmergencia: () -> Unit,
    onSiguienteContactoEmergencia: () -> Unit,
    onCancelarEmergencia: () -> Unit,
    onAbrirPapelera: () -> Unit,
    onCerrarPapelera: () -> Unit,
    onLimpiarEstado: () -> Unit,
    onAgregarClick: () -> Unit,
    onCerrarDialogoAgregar: () -> Unit,
    onGuardarNuevoContacto: (String, String) -> Unit,
    onEditarClick: (Contacto) -> Unit,
    onCerrarDialogoEditar: () -> Unit,
    onGuardarEdicion: (Contacto, String, String) -> Unit,
    onRestaurarContacto: (Contacto) -> Unit,
    onVaciarPapelera: () -> Unit,
    onGrabarClick: (Contacto) -> Unit,
    mostrarHuevoPascua: Boolean,
    onCerrarHuevoPascua: () -> Unit,
    mostrarCreditos: Boolean,
    onAbrirCreditos: () -> Unit,
    onCerrarCreditos: () -> Unit,
    mostrarDialogoOtrosCasos: Boolean,
    detalleOtrosCasos: String,
    onCerrarOtrosCasos: () -> Unit,
    mostrarAvisoMenor: Boolean,
    mensajeAvisoMenor: String,
    onCerrarAvisoMenor: () -> Unit,
    mostrarDialogoFatal: Boolean,
    onContinuarFatal: () -> Unit,
    onSalirFatal: () -> Unit,
    mostrarDialogoDuplicado: Boolean,
    detalleDuplicado: String,
    onCerrarDuplicado: () -> Unit,
    onSonidoClick: () -> Unit,
    onSonidoAlterno: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var menuAjustesAbierto by remember { mutableStateOf(false) }

    LaunchedEffect(estado, autoLimpiarEstado) {
        if (estado.isNotBlank() && autoLimpiarEstado) {
            delay(4000)
            onLimpiarEstado()
        }
    }

    Scaffold(
        topBar = {
            Surface(
                color = VerdeSaludPrincipal,
                shadowElevation = 4.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp, top = 4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp, end = 12.dp, top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            IconButton(onClick = {
                                onSonidoAlterno()
                                menuAjustesAbierto = true
                            }) {
                                Icon(
                                    Icons.Filled.Settings,
                                    contentDescription = "Ajustes",
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = menuAjustesAbierto,
                                onDismissRequest = { menuAjustesAbierto = false }
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (modoAplausoActivo) "Encontrar teléfono: ACTIVADO" else "Encontrar teléfono: DESACTIVADO",
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (modoAplausoActivo) VerdeSaludPrincipal else Color.Black
                                        )
                                    },
                                    onClick = {
                                        onSonidoClick()
                                        onToggleModoAplauso()
                                        menuAjustesAbierto = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Ajustes generales...", fontSize = 17.sp, fontWeight = FontWeight.Bold) },
                                    onClick = {
                                        onSonidoAlterno()
                                        menuAjustesAbierto = false
                                        onAbrirAjustesGenerales()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Autores...", fontSize = 17.sp, fontWeight = FontWeight.Bold) },
                                    onClick = {
                                        onSonidoAlterno()
                                        menuAjustesAbierto = false
                                        onAbrirCreditos()
                                    }
                                )
                            }
                        }

                        TextButton(
                            onClick = {
                                onSonidoAlterno()
                                onAbrirPapelera()
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                if (contactosEliminados.isEmpty()) "Papelera"
                                else "Papelera (${contactosEliminados.size})",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Mis Contactos",
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        Button(
                            onClick = {
                                onSonidoClick()
                                onIniciarEmergencia()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RojoAccion,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(20.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                Icons.Filled.Warning,
                                contentDescription = "Emergencia SOS",
                                modifier = Modifier.size(20.dp),
                                tint = Color.White
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("SOS", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    onSonidoClick()
                    onAgregarClick()
                },
                containerColor = VerdeSaludPrincipal,
                contentColor = Color.White,
                icon = { Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(24.dp)) },
                text = { Text("Agregar", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFA5D6A7),
                            Color(0xFFE8F5E9),
                            Color.White
                        )
                    )
                )
        ) {
            Column(modifier = Modifier.fillMaxSize()) {

                if (estado.isNotBlank()) {
                    Text(
                        text = estado,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFFFF3CD))
                            .padding(18.dp),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (contactos.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "No hay contactos todavía\nPulsa 'Agregar' para crear el primero.",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(32.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(contactos) { contacto ->
                            TarjetaContacto(
                                contacto = contacto,
                                onGrabarClick = {
                                    onSonidoClick()
                                    onGrabarClick(contacto)
                                },
                                onMensajeClick = {
                                    onSonidoClick()
                                    onMensajeContactoClick(contacto)
                                },
                                onEditarClick = { onEditarClick(contacto) },
                                onEliminarClick = {
                                    onSonidoAlterno()
                                    onSolicitarEliminarContacto(contacto)
                                },
                                onSonidoAlterno = onSonidoAlterno
                            )
                        }
                    }
                }
            }

            if (contactoAEliminar != null) {
                DialogoConfirmarEliminar(
                    contacto = contactoAEliminar,
                    onConfirmar = {
                        onConfirmarEliminarContacto(contactoAEliminar)
                        coroutineScope.launch {
                            val resultado = snackbarHostState.showSnackbar(
                                message = "${contactoAEliminar.nombre} fue eliminado",
                                actionLabel = "Deshacer",
                                duration = SnackbarDuration.Short
                            )
                            if (resultado == SnackbarResult.ActionPerformed) {
                                onRestaurarContacto(contactoAEliminar)
                            }
                        }
                    },
                    onCancelar = onCancelarEliminarContacto,
                    onSonidoClick = onSonidoClick,
                    onSonidoAlterno = onSonidoAlterno
                )
            }

            if (aplausoDetectado) {
                DialogoAplausoDetectado(
                    onDetener = onDetenerAlarmaAplauso,
                    onSonidoClick = onSonidoClick
                )
            }

            if (mostrarBurbuja911) {
                DialogoBurbuja911(
                    progreso = progreso911,
                    onCancelar = onCancelarBurbuja911
                )
            }

            if (mostrarDialogoCaida) {
                DialogoCaidaDetectada(
                    tiempoRestante = tiempoRestanteCaida,
                    onCancelar = onCancelarCaida,
                    onSonidoClick = onSonidoClick
                )
            }

            if (mostrarDialogoAjustesGenerales) {
                DialogoAjustesGenerales(
                    musicaActivada = musicaFondoActivada,
                    sensibilidadAplauso = sensibilidadAplauso,
                    volumenAlarma = volumenAlarmaAplauso,
                    deteccionCaidas = deteccionCaidasActivada,
                    sensibilidadCaida = sensibilidadCaida,
                    destinoEmergencia = destinoEmergencia,
                    onCambiarMusica = onCambiarMusicaFondo,
                    onCambiarSensibilidadAplauso = onCambiarSensibilidadAplauso,
                    onCambiarVolumenAlarma = onCambiarVolumenAlarmaAplauso,
                    onCambiarDeteccionCaidas = onCambiarDeteccionCaidas,
                    onCambiarSensibilidadCaida = onCambiarSensibilidadCaida,
                    onCambiarDestinoEmergencia = onCambiarDestinoEmergencia,
                    onCerrar = onCerrarAjustesGenerales,
                    onSonidoClick = onSonidoClick
                )
            }

            if (mostrarDialogoAgregar) {
                DialogoContacto(
                    titulo = "Nuevo contacto",
                    nombreInicial = "",
                    numeroInicial = "",
                    onGuardar = { nombre, numero -> onGuardarNuevoContacto(nombre, numero) },
                    onCancelar = onCerrarDialogoAgregar,
                    onSonidoClick = onSonidoClick,
                    onSonidoAlterno = onSonidoAlterno
                )
            }

            if (contactoEditando != null) {
                DialogoContacto(
                    titulo = "Modificar contacto",
                    nombreInicial = contactoEditando.nombre,
                    numeroInicial = contactoEditando.numero,
                    onGuardar = { nombre, numero -> onGuardarEdicion(contactoEditando, nombre, numero) },
                    onCancelar = onCerrarDialogoEditar,
                    onSonidoClick = onSonidoClick,
                    onSonidoAlterno = onSonidoAlterno
                )
            }

            if (mostrarPapelera) {
                DialogoPapelera(
                    contactosEliminados = contactosEliminados,
                    onRestaurar = { contacto -> onRestaurarContacto(contacto) },
                    onVaciar = onVaciarPapelera,
                    onCerrar = onCerrarPapelera,
                    onSonidoClick = onSonidoClick,
                    onSonidoAlterno = onSonidoAlterno
                )
            }

            if (mostrarHuevoPascua) {
                DialogoKirkpoleon(onCerrar = onCerrarHuevoPascua, onSonidoAlterno = onSonidoAlterno)
            }

            if (mostrarCreditos) {
                DialogoCreditos(onCerrar = onCerrarCreditos, onSonidoAlterno = onSonidoAlterno)
            }

            if (mostrarDialogoOtrosCasos) {
                DialogoOtrosCasos(
                    detalle = detalleOtrosCasos,
                    onCerrar = onCerrarOtrosCasos,
                    onSonidoClick = onSonidoClick
                )
            }

            if (mostrarAvisoMenor) {
                DialogoAvisoMenor(
                    mensaje = mensajeAvisoMenor,
                    onCerrar = onCerrarAvisoMenor,
                    onSonidoClick = onSonidoClick
                )
            }

            if (mostrarDialogoFatal) {
                DialogoFatal(
                    onContinuar = onContinuarFatal,
                    onSalir = onSalirFatal,
                    onSonidoClick = onSonidoClick,
                    onSonidoAlterno = onSonidoAlterno
                )
            }

            if (mostrarDialogoDuplicado) {
                DialogoDuplicado(
                    detalle = detalleDuplicado,
                    onCerrar = onCerrarDuplicado,
                    onSonidoClick = onSonidoClick
                )
            }

            if (mostrarDialogoEmergencia) {
                DialogoModoEmergencia(
                    contactos = contactos,
                    indiceContactoActual = indiceContactoEmergencia,
                    tiempoRestante = tiempoRestanteEmergencia,
                    cuentaRegresivaActiva = cuentaRegresivaEmergenciaActiva,
                    onLlamarAhora = onLlamarContactoActualEmergencia,
                    onSiguienteContacto = onSiguienteContactoEmergencia,
                    onCancelar = onCancelarEmergencia,
                    onSonidoClick = onSonidoClick,
                    onSonidoAlterno = onSonidoAlterno
                )
            }
        }
    }
}

@Composable
fun TarjetaContacto(
    contacto: Contacto,
    onGrabarClick: () -> Unit,
    onMensajeClick: () -> Unit,
    onEliminarClick: () -> Unit,
    onEditarClick: () -> Unit,
    onSonidoAlterno: () -> Unit
) {
    var menuAbierto by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp)) {

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column {
                    Text(contacto.nombre, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = VerdeSaludPrincipal)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(contacto.numero, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Color.DarkGray)
                }

                Box {
                    IconButton(onClick = { menuAbierto = true }) {
                        Text("⋮", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = VerdeSaludPrincipal)
                    }
                    DropdownMenu(
                        expanded = menuAbierto,
                        onDismissRequest = { menuAbierto = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Modificar contacto", fontSize = 18.sp) },
                            onClick = {
                                onSonidoAlterno()
                                menuAbierto = false
                                onEditarClick()
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onGrabarClick,
                    modifier = Modifier.weight(1f).height(54.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VerdeSaludPrincipal),
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) {
                    Text("Grabar NFC", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = onMensajeClick,
                    modifier = Modifier.weight(1f).height(54.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VerdeSaludAccion),
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) {
                    Icon(Icons.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Mensaje", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onEliminarClick,
                    modifier = Modifier.weight(1f).height(54.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = RojoAccion),
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Eliminar", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun DialogoContacto(
    titulo: String,
    nombreInicial: String,
    numeroInicial: String,
    onGuardar: (String, String) -> Unit,
    onCancelar: () -> Unit,
    onSonidoClick: () -> Unit,
    onSonidoAlterno: () -> Unit
) {
    var nombre by remember { mutableStateOf(nombreInicial) }
    var numero by remember { mutableStateOf(numeroInicial) }

    Dialog(onDismissRequest = onCancelar) {
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(titulo, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = VerdeSaludPrincipal)
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedTextField(
                    value = nombre,
                    onValueChange = { nombre = it },
                    label = { Text("Nombre", fontSize = 18.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = numero,
                    onValueChange = { nuevoValor ->
                        numero = nuevoValor.filter { it.isDigit() || it == '+' }
                    },
                    label = { Text("Número +52449...", fontSize = 18.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        onClick = {
                            onSonidoAlterno()
                            onCancelar()
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = RojoAccion)
                    ) { Text("Cancelar", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (nombre.isNotBlank() && numero.isNotBlank()) {
                                onSonidoClick()
                                onGuardar(nombre, numero)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = VerdeSaludPrincipal)
                    ) { Text("Guardar!", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
fun DialogoPapelera(
    contactosEliminados: List<Contacto>,
    onRestaurar: (Contacto) -> Unit,
    onVaciar: () -> Unit,
    onCerrar: () -> Unit,
    onSonidoClick: () -> Unit,
    onSonidoAlterno: () -> Unit
) {
    var confirmandoVaciado by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onCerrar) {
        Card(shape = RoundedCornerShape(18.dp)) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text("Papelera", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = VerdeSaludPrincipal)
                Spacer(modifier = Modifier.height(14.dp))

                if (contactosEliminados.isEmpty()) {
                    Text(
                        "No hay contactos eliminados aun!",
                        fontSize = 18.sp,
                        color = Color.DarkGray,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 340.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(contactosEliminados) { contacto ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(contacto.nombre, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                    Text(contacto.numero, fontSize = 16.sp, color = Color.DarkGray)
                                }
                                Button(
                                    onClick = {
                                        onSonidoClick()
                                        onRestaurar(contacto)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = VerdeSaludPrincipal)
                                ) {
                                    Text("Restaurar", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    if (confirmandoVaciado) {
                        Text(
                            "¿Borrar todo para siempre?\nEsto no se podra deshacer",
                            fontSize = 17.sp,
                            color = RojoAccion,
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TextButton(
                                onClick = {
                                    onSonidoAlterno()
                                    onVaciar()
                                    confirmandoVaciado = false
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Borrarlo todo", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    onSonidoClick()
                                    confirmandoVaciado = false
                                },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = VerdeSaludPrincipal)
                            ) {
                                Text("Cancelar", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                onSonidoAlterno()
                                confirmandoVaciado = true
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = RojoAccion),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Vaciar papelera", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = {
                        onSonidoAlterno()
                        onCerrar()
                    }) { Text("Cerrar", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
fun DialogoKirkpoleon(onCerrar: () -> Unit, onSonidoAlterno: () -> Unit) {
    Dialog(
        onDismissRequest = onCerrar,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            Image(
                painter = painterResource(id = R.drawable.kirkpoleon),
                contentDescription = "Kirkpoleon is calling",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            TextButton(
                onClick = {
                    onSonidoAlterno()
                    onCerrar()
                },
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(20.dp)
            ) {
                Text("Cerrar", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun DialogoCreditos(onCerrar: () -> Unit, onSonidoAlterno: () -> Unit) {
    Dialog(
        onDismissRequest = onCerrar,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NegroCreditos)
        ) {
            Image(
                painter = painterResource(id = R.drawable.creditosx),
                contentDescription = "Créditos",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp)
                    .align(Alignment.Center)
            )
            TextButton(
                onClick = {
                    onSonidoAlterno()
                    onCerrar()
                },
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(20.dp)
            ) {
                Text("Cerrar", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun DialogoOtrosCasos(
    detalle: String,
    onCerrar: () -> Unit,
    onSonidoClick: () -> Unit
) {
    Dialog(onDismissRequest = onCerrar) {
        Card(shape = RoundedCornerShape(18.dp)) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text("¿Por qué falló?", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = RojoAccion)
                Spacer(modifier = Modifier.height(12.dp))
                Text(detalle, fontSize = 18.sp, color = Color.DarkGray)
                Spacer(modifier = Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            onSonidoClick()
                            onCerrar()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = VerdeSaludPrincipal)
                    ) { Text("Entendido", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
fun DialogoAvisoMenor(
    mensaje: String,
    onCerrar: () -> Unit,
    onSonidoClick: () -> Unit
) {
    Dialog(onDismissRequest = onCerrar) {
        Card(shape = RoundedCornerShape(18.dp)) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(mensaje, fontSize = 18.sp, color = Color.DarkGray)
                Spacer(modifier = Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        onClick = {
                            onSonidoClick()
                            onCerrar()
                        }
                    ) { Text("Cerrar", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
fun DialogoDuplicado(
    detalle: String,
    onCerrar: () -> Unit,
    onSonidoClick: () -> Unit
) {
    Dialog(onDismissRequest = onCerrar) {
        Card(shape = RoundedCornerShape(18.dp)) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text("Contacto duplicado", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = RojoAccion)
                Spacer(modifier = Modifier.height(12.dp))
                Text(detalle, fontSize = 18.sp, color = Color.DarkGray)
                Spacer(modifier = Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            onSonidoClick()
                            onCerrar()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = VerdeSaludPrincipal)
                    ) { Text("Entendido", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
fun DialogoFatal(
    onContinuar: () -> Unit,
    onSalir: () -> Unit,
    onSonidoClick: () -> Unit,
    onSonidoAlterno: () -> Unit
) {
    Dialog(onDismissRequest = {}) {
        Card(shape = RoundedCornerShape(18.dp)) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text("Fallo\nEste celular no cuenta NFC :(", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = RojoAccion)
                Spacer(modifier = Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        onClick = {
                            onSonidoAlterno()
                            onSalir()
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = RojoAccion)
                    ) { Text("Salir", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSonidoClick()
                            onContinuar()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = VerdeSaludPrincipal)
                    ) { Text("Continuar en la app", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
fun DialogoModoEmergencia(
    contactos: List<Contacto>,
    indiceContactoActual: Int,
    tiempoRestante: Int,
    cuentaRegresivaActiva: Boolean,
    onLlamarAhora: () -> Unit,
    onSiguienteContacto: () -> Unit,
    onCancelar: () -> Unit,
    onSonidoClick: () -> Unit,
    onSonidoAlterno: () -> Unit
) {
    val contactoActual = contactos.getOrNull(indiceContactoActual)
    val esUltimoContacto = indiceContactoActual >= contactos.size - 1

    Dialog(
        onDismissRequest = onCancelar,
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF0F0))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Filled.Warning,
                        contentDescription = null,
                        tint = RojoAccion,
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "Emergencia...",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = RojoAccion
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (contactoActual != null && indiceContactoActual < contactos.size) {
                    Text(
                        "Contacto ${indiceContactoActual + 1} de ${contactos.size}",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.DarkGray
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        contactoActual.nombre,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        color = Color.Black
                    )
                    Text(
                        contactoActual.numero,
                        fontSize = 22.sp,
                        color = Color.DarkGray,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    if (cuentaRegresivaActiva) {
                        Text(
                            "Llamando en $tiempoRestante segundos...",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = RojoAccion
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { (3 - tiempoRestante) / 3f },
                            modifier = Modifier.fillMaxWidth().height(8.dp),
                            color = RojoAccion
                        )
                    } else {
                        Text(
                            "Si no contesta, se llamará automáticamente al siguiente contacto...",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.DarkGray,
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = {
                                onSonidoClick()
                                onLlamarAhora()
                            },
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = RojoAccion)
                        ) {
                            Icon(Icons.Filled.Phone, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Llamar a ${contactoActual.nombre}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }

                        if (!esUltimoContacto) {
                            Button(
                                onClick = {
                                    onSonidoClick()
                                    onSiguienteContacto()
                                },
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = VerdeSaludPrincipal)
                            ) {
                                Text("Siguiente contacto", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                onSonidoAlterno()
                                onCancelar()
                            },
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.DarkGray)
                        ) {
                            Text("Cancelar emergencia", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    Text(
                        "Llamadas a contactos completadas.",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        color = VerdeSaludPrincipal
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        "Al presionar los botones de Volumen Arriba y Abajo juntos, se marcará directamente al 911 de emergencia.",
                        fontSize = 16.sp,
                        color = Color.DarkGray,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(
                        onClick = {
                            onSonidoClick()
                            onCancelar()
                        },
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VerdeSaludPrincipal)
                    ) {
                        Text("Entendido", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun DialogoConfirmarEliminar(
    contacto: Contacto,
    onConfirmar: () -> Unit,
    onCancelar: () -> Unit,
    onSonidoClick: () -> Unit,
    onSonidoAlterno: () -> Unit
) {
    Dialog(onDismissRequest = onCancelar) {
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text("¿Eliminar contacto?", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = RojoAccion)
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    "¿Estás seguro de que deseas eliminar a ${contacto.nombre}?\n\nEl contacto se moverá a la papelera.",
                    fontSize = 18.sp,
                    color = Color.DarkGray
                )
                Spacer(modifier = Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        onClick = {
                            onSonidoAlterno()
                            onCancelar()
                        }
                    ) {
                        Text("Cancelar", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSonidoClick()
                            onConfirmar()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = RojoAccion)
                    ) {
                        Text("Sí, eliminar", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun DialogoAplausoDetectado(
    onDetener: () -> Unit,
    onSonidoClick: () -> Unit
) {
    Dialog(
        onDismissRequest = onDetener,
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = VerdeSaludPrincipal)
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Aplauso detectado", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, textAlign = TextAlign.Center)
                Spacer(modifier = Modifier.height(16.dp))
                Text("Aqui estoy!", fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Color.White, textAlign = TextAlign.Center)
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = {
                        onSonidoClick()
                        onDetener()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White)
                ) {
                    Text("Detener Alarma ", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = VerdeSaludPrincipal)
                }
            }
        }
    }
}

@Composable
fun DialogoCaidaDetectada(
    tiempoRestante: Int,
    onCancelar: () -> Unit,
    onSonidoClick: () -> Unit
) {
    Dialog(
        onDismissRequest = onCancelar,
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF0F0))
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Filled.Warning,
                        contentDescription = null,
                        tint = RojoAccion,
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "¡CAÍDA DETECTADA!",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = RojoAccion
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    "¿Te encuentras bien?",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    "El Modo Emergencia se activará en $tiempoRestante segundos...",
                    fontSize = 18.sp,
                    color = Color.DarkGray,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(16.dp))

                LinearProgressIndicator(
                    progress = { (10 - tiempoRestante) / 10f },
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    color = RojoAccion
                )

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = {
                        onSonidoClick()
                        onCancelar()
                    },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VerdeSaludPrincipal)
                ) {
                    Text("Estoy bien / Cancelar", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun DialogoAjustesGenerales(
    musicaActivada: Boolean,
    sensibilidadAplauso: Float,
    volumenAlarma: Float,
    deteccionCaidas: Boolean,
    sensibilidadCaida: Float,
    destinoEmergencia: String,
    onCambiarMusica: (Boolean) -> Unit,
    onCambiarSensibilidadAplauso: (Float) -> Unit,
    onCambiarVolumenAlarma: (Float) -> Unit,
    onCambiarDeteccionCaidas: (Boolean) -> Unit,
    onCambiarSensibilidadCaida: (Float) -> Unit,
    onCambiarDestinoEmergencia: (String) -> Unit,
    onCerrar: () -> Unit,
    onSonidoClick: () -> Unit
) {
    Dialog(onDismissRequest = onCerrar) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = null,
                        tint = VerdeSaludPrincipal,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "Ajustes generales",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = VerdeSaludPrincipal
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Column {
                    Text(
                        "Destino de emergencia",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "¿A quién llamar en caso de SOS o caída?",
                        fontSize = 14.sp,
                        color = Color.Gray
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                onSonidoClick()
                                onCambiarDestinoEmergencia("CONTACTOS")
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (destinoEmergencia == "CONTACTOS") VerdeSaludPrincipal else Color.LightGray,
                                contentColor = if (destinoEmergencia == "CONTACTOS") Color.White else Color.Black
                            )
                        ) {
                            Text("Contactos", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = {
                                onSonidoClick()
                                onCambiarDestinoEmergencia("911")
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (destinoEmergencia == "911") RojoAccion else Color.LightGray,
                                contentColor = if (destinoEmergencia == "911") Color.White else Color.Black
                            )
                        ) {
                            Text("Llamar al 911", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // TARJETA ROJA: DETECCIÓN DE CAÍDAS (ACELERÓMETRO)
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF0F0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("🚨", fontSize = 22.sp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        "Detección de Caídas",
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = RojoAccion
                                    )
                                    Text(
                                        "Acelerómetro (Impactos de caída)",
                                        fontSize = 13.sp,
                                        color = Color.DarkGray
                                    )
                                }
                            }
                            Switch(
                                checked = deteccionCaidas,
                                onCheckedChange = {
                                    onSonidoClick()
                                    onCambiarDeteccionCaidas(it)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = RojoAccion
                                )
                            )
                        }

                        if (deteccionCaidas) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                "Sensibilidad de Caídas:",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black
                            )
                            Text(
                                when {
                                    sensibilidadCaida < 20.0f -> "Alta (muy sensible ante golpes/caídas)"
                                    sensibilidadCaida < 35.0f -> "Media (recomendada)"
                                    else -> "Baja (requiere caídas muy fuertes)"
                                },
                                fontSize = 13.sp,
                                color = Color.DarkGray
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Slider(
                                value = 55.0f - sensibilidadCaida,
                                onValueChange = { value ->
                                    onCambiarSensibilidadCaida(55.0f - value)
                                },
                                valueRange = 10.0f..40.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = RojoAccion,
                                    activeTrackColor = RojoAccion
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // TARJETA VERDE: ENCONTRAR TELÉFONO POR APLAUSOS
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F5E9)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("👏", fontSize = 22.sp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    "Encontrar mi Teléfono",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = VerdeSaludPrincipal
                                )
                                Text(
                                    "Micrófono (Sonido de aplausos)",
                                    fontSize = 13.sp,
                                    color = Color.DarkGray
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            "Sensibilidad de Aplausos:",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.Black
                        )
                        Text(
                            when {
                                sensibilidadAplauso < 15000f -> "Alta (detecta aplausos suaves)"
                                sensibilidadAplauso < 25000f -> "Media (recomendada)"
                                else -> "Baja (requiere aplausos más fuertes)"
                            },
                            fontSize = 13.sp,
                            color = Color.DarkGray
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Slider(
                            value = 35000f - sensibilidadAplauso,
                            onValueChange = { value ->
                                onCambiarSensibilidadAplauso(35000f - value)
                            },
                            valueRange = 5000f..25000f,
                            colors = SliderDefaults.colors(
                                thumbColor = VerdeSaludPrincipal,
                                activeTrackColor = VerdeSaludPrincipal
                            )
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp), color = Color.LightGray)

                Column {
                    Text(
                        "Volumen de la alarma",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Volumen al sonar: ${(volumenAlarma * 100).toInt()}%",
                        fontSize = 14.sp,
                        color = Color.DarkGray
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Slider(
                        value = volumenAlarma,
                        onValueChange = { value ->
                            onCambiarVolumenAlarma(value)
                        },
                        valueRange = 0.1f..1.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = VerdeSaludPrincipal,
                            activeTrackColor = VerdeSaludPrincipal
                        )
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp), color = Color.LightGray)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Música de fondo",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Música del menú principal",
                            fontSize = 14.sp,
                            color = Color.Gray
                        )
                    }
                    Switch(
                        checked = musicaActivada,
                        onCheckedChange = {
                            onSonidoClick()
                            onCambiarMusica(it)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = VerdeSaludPrincipal
                        )
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = {
                            onSonidoClick()
                            onCerrar()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = VerdeSaludPrincipal)
                    ) {
                        Text("Guardar y cerrar", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun DialogoBurbuja911(
    progreso: Float,
    onCancelar: () -> Unit
) {
    Dialog(
        onDismissRequest = onCancelar,
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF111111)),
            elevation = CardDefaults.cardElevation(10.dp)
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "EMERGENCIA 911",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(20.dp))

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(140.dp)
                ) {
                    CircularProgressIndicator(
                        progress = { 1f },
                        modifier = Modifier.fillMaxSize(),
                        color = Color(0x44FF0000),
                        strokeWidth = 12.dp
                    )

                    CircularProgressIndicator(
                        progress = { progreso },
                        modifier = Modifier.fillMaxSize(),
                        color = RojoAccion,
                        strokeWidth = 12.dp
                    )

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "911",
                            fontSize = 38.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = RojoAccion
                        )
                        Text(
                            "${(progreso * 100).toInt()}%",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    "Mantén presionados ambos botones de volumen...",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    "Suelta los botones para cancelar",
                    fontSize = 14.sp,
                    color = Color.LightGray,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
