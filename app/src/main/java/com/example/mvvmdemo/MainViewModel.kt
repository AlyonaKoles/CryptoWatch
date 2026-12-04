package com.example.mvvmdemo

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.IOException

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("quotes", Context.MODE_PRIVATE)
    private val api = CoinCapApi()
    private val saved = JSONArray(prefs.getString("history", "[]"))
    val history = MutableLiveData((0 until saved.length()).map { Quote.read(saved.getJSONObject(it)) })
    val status = MutableLiveData("")
    val loading = MutableLiveData(false)
    var coin = prefs.getString("coin", "ETH") ?: "ETH"
        private set
    var fiat = prefs.getString("fiat", "USD") ?: "USD"
        private set
    var interval = prefs.getInt("interval", 30)
        private set
    var automatic = prefs.getBoolean("automatic", false)
        private set
    private var key = ""
    val hasKey get() = key.isNotBlank()
    private var visible = false
    private var timer: Job? = null
    private var request: Job? = null

    fun credentials(value: String) {
        key = value.trim()
        cancelRequest()
        status.value = ""
        schedule()
    }

    fun select(symbol: String, currency: String) {
        if (coin == symbol && fiat == currency) return
        coin = symbol
        fiat = currency
        prefs.edit().putString("coin", coin).putString("fiat", fiat).apply()
        cancelRequest()
        status.value = ""
        schedule()
    }

    private fun cancelRequest() {
        request?.cancel()
        loading.value = false
    }

    fun refresh() {
        if (request?.isActive == true || !hasKey) return
        request = viewModelScope.launch {
            loading.value = true
            status.value = "Загружаем курс…"
            try {
                val quote = api.quote(coin, fiat, key)
                val entries = (listOf(quote) + history.value.orEmpty()).take(200)
                val json = JSONArray()
                entries.forEach { json.put(it.json()) }
                prefs.edit().putString("history", json.toString()).apply()
                history.value = entries
                status.value = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status.value = if (e is IOException && e.javaClass == IOException::class.java)
                    e.message else "Не удалось получить курс. Проверь интернет и повтори запрос."
            } finally {
                if (isActive) loading.value = false
            }
        }
    }

    fun timerSettings(enabled: Boolean, seconds: Int) {
        automatic = enabled
        interval = seconds
        prefs.edit().putBoolean("automatic", enabled).putInt("interval", seconds).apply()
        schedule()
    }

    fun visibility(active: Boolean) {
        visible = active
        schedule()
    }

    private fun schedule() {
        timer?.cancel()
        if (!automatic || !visible || !hasKey) return
        timer = viewModelScope.launch {
            while (isActive) {
                delay(interval * 1000L)
                refresh()
            }
        }
    }
}
