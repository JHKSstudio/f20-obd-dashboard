package dev.jhks.f20obd.app

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import dev.jhks.f20obd.core.ObdLink
import dev.jhks.f20obd.core.StreamObdLink
import java.io.IOException
import java.util.UUID

/** Classic Bluetooth (SPP) access to an ELM327 adapter that is already paired in Android's settings. */
object BluetoothObd {
    private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    data class Paired(val name: String, val address: String)

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun pairedDevices(context: Context): List<Paired> {
        if (!hasPermission(context)) return emptyList()
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
        return adapter.bondedDevices.orEmpty()
            .map { Paired(it.name ?: it.address, it.address) }
            .sortedWith(compareByDescending<Paired> { looksLikeObd(it.name) }.thenBy { it.name })
    }

    private fun looksLikeObd(name: String): Boolean {
        val n = name.uppercase()
        return listOf("OBD", "ELM", "327", "JF", "VLINK", "V-LINK").any { it in n }
    }

    /** Opens the serial link. Blocking; call off the main thread. */
    @SuppressLint("MissingPermission")
    fun open(context: Context, address: String): ObdLink {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: throw IOException("이 기기에 블루투스가 없습니다")
        val device: BluetoothDevice = adapter.getRemoteDevice(address)
        val socket = connect { device.createRfcommSocketToServiceRecord(SPP) }
            ?: connect { device.createInsecureRfcommSocketToServiceRecord(SPP) }
            ?: throw IOException("어댑터에 연결하지 못했습니다. 시동(또는 점화)을 켜고 다시 시도하세요")
        return StreamObdLink(socket.inputStream, socket.outputStream, onClose = {
            try { socket.close() } catch (_: IOException) {}
        })
    }

    private fun connect(make: () -> BluetoothSocket): BluetoothSocket? {
        var socket: BluetoothSocket? = null
        return try {
            socket = make()
            socket.connect()
            socket
        } catch (e: IOException) {
            try { socket?.close() } catch (_: IOException) {}
            null
        }
    }
}
