package com.example.mvvmdemo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.math.BigDecimal
import java.math.MathContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.NumberFormat
import java.text.DateFormat
import java.util.Date

data class Quote(val coin: String, val fiat: String, val price: BigDecimal, val timestamp: Long) {
    fun amount(): String = NumberFormat.getNumberInstance().apply {
        maximumFractionDigits = if (price < BigDecimal.ONE) 8 else 2
    }.format(price) + " " + fiat

    fun row(): String = "$coin / $fiat    ·    ${amount()}\n" +
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(timestamp))

    fun json() = JSONObject().put("coin", coin).put("fiat", fiat)
        .put("price", price.toPlainString()).put("timestamp", timestamp)

    companion object {
        fun read(obj: JSONObject) = Quote(obj.getString("coin"), obj.getString("fiat"),
            obj.getString("price").toBigDecimal(), obj.getLong("timestamp"))
    }
}

class CoinCapApi {
    companion object {
        val coins = listOf("ETH", "BTC", "SOL", "ADA")
        val currencies = linkedMapOf("USD" to "united-states-dollar", "EUR" to "euro", "JPY" to "japanese-yen")
    }

    suspend fun quote(coin: String, fiat: String, key: String): Quote = withContext(Dispatchers.IO) {
        val response = request("price/bysymbol/$coin", key)
        val usd = positive(response.getJSONArray("data").optString(0))
        val price = if (fiat == "USD") usd else {
            val rate = request("rates/${currencies.getValue(fiat)}", key).getJSONObject("data")
            if (rate.optString("symbol") != fiat) throw IOException("CoinCap вернул другую валюту.")
            usd.divide(positive(rate.optString("rateUsd")), MathContext.DECIMAL128)
        }
        Quote(coin, fiat, price, response.getLong("timestamp"))
    }

    private fun positive(text: String): BigDecimal =
        text.toBigDecimalOrNull()?.takeIf { it.signum() > 0 } ?: throw IOException("Курс пока недоступен.")

    private fun request(path: String, key: String): JSONObject {
        val encoded = URLEncoder.encode(key, "UTF-8")
        val connection = URL("https://rest.coincap.io/v3/$path?apiKey=$encoded").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8000
            connection.readTimeout = 10000
            connection.instanceFollowRedirects = false
            return when (val status = connection.responseCode) {
                200 -> connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
                401, 403 -> throw IOException("Проверь ключ и права доступа в CoinCap.")
                429 -> throw IOException("Достигнут лимит запросов CoinCap. Попробуй позже.")
                else -> throw IOException("Ошибка CoinCap (HTTP $status).")
            }
        } finally {
            connection.disconnect()
        }
    }
}
