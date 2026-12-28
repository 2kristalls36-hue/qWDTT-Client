package com.wdtt.client

import android.os.Build

/**
 * «OnePlus CPH2747» for the server: the manufacturer, unless the model begins with it, and the
 * model. Empty — the model is not known. Nothing else about the device is told: no serial
 * numbers, accounts or the name the phone was given. The engine cuts and encodes it (modelField).
 */
internal fun deviceModel(manufacturer: String?, model: String?): String {
    fun known(value: String?) = value.orEmpty().trim().takeUnless { it.equals(Build.UNKNOWN, ignoreCase = true) }.orEmpty()
    val maker = known(manufacturer)
    val name = known(model)
    return if (name.isEmpty() || maker.isEmpty() || name.startsWith(maker, ignoreCase = true)) name else "$maker $name"
}
