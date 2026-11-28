package com.fborowy.finanse30.data.remote

import com.fborowy.finanse30.domain.model.DateRange
import com.fborowy.finanse30.domain.model.ExchangeRate
import java.io.IOException
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.format.DateTimeParseException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

private const val BASE_URL = "https://api.nbp.pl/api/exchangerates/rates"

/** Table A is published every working day and table B weekly, for the currencies A leaves out. */
private val TABLES = listOf("A", "B")

private const val TIMEOUT_MILLIS = 15_000

/**
 * Reads average exchange rates from the web API of NBP (the Polish central bank). Only a currency
 * code and dates are sent.
 */
internal class NbpClient @Inject constructor() {

    /**
     * The rates of [currencyCode] in the tables published in [range], from table A, or else B. Empty
     * when no table came out then; null when NBP couldn't be reached or answered with an error.
     */
    suspend fun rates(currencyCode: String, range: DateRange): List<ExchangeRate>? = withContext(Dispatchers.IO) {
        for (table in TABLES) {
            // NBP answers "not found" both for days without a table and for a currency of the other table.
            val body = when (val response = get("$BASE_URL/$table/$currencyCode/${range.from}/${range.to}/?format=json")) {
                is Response.Found -> response.body
                Response.NotFound -> continue
                Response.Failed -> return@withContext null
            }
            // An answer that can't be read counts as an error, so its days are asked for again later.
            return@withContext try {
                parseNbpRates(body)
            } catch (_: JSONException) {
                null
            } catch (_: DateTimeParseException) {
                null
            } catch (_: NumberFormatException) {
                null
            }
        }
        emptyList()
    }

    private fun get(url: String): Response {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty("Accept", "application/json")
            when (connection.responseCode) {
                HttpURLConnection.HTTP_OK -> Response.Found(connection.inputStream.bufferedReader().use { it.readText() })
                HttpURLConnection.HTTP_NOT_FOUND -> Response.NotFound
                else -> Response.Failed
            }
        } catch (_: IOException) {
            Response.Failed
        } finally {
            connection.disconnect()
        }
    }

    private sealed interface Response {
        data class Found(val body: String) : Response
        data object NotFound : Response
        data object Failed : Response
    }
}

/**
 * The rates in an NBP answer such as
 * `{"table":"A","code":"EUR","rates":[{"effectiveDate":"2026-11-20","mid":4.4559}]}`. Each `mid` is
 * the złoty price of one unit, read through its text so no digits are lost.
 */
internal fun parseNbpRates(json: String): List<ExchangeRate> {
    val answer = JSONObject(json)
    val code = answer.getString("code")
    val rates = answer.getJSONArray("rates")
    return (0 until rates.length()).map { index ->
        val rate = rates.getJSONObject(index)
        ExchangeRate(
            currencyCode = code,
            date = LocalDate.parse(rate.getString("effectiveDate")),
            plnPerUnit = BigDecimal(rate.get("mid").toString()),
        )
    }
}
