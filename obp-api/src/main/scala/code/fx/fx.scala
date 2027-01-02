/**
Open Bank Project - API
Copyright (C) 2011-2026, TESOBE GmbH.

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU Affero General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU Affero General Public License for more details.

You should have received a copy of the GNU Affero General Public License
along with this program.  If not, see <http://www.gnu.org/licenses/>.

Email: contact@tesobe.com
TESOBE GmbH.
Osloer Strasse 16/17
Berlin 13359, Germany

This product includes software developed at
TESOBE (http://www.tesobe.com/)

  */

package code.fx

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.cache.Caching
import code.api.util.{APIUtil, CallContext, CustomJsonFormats}
import code.bankconnectors.LocalMappedConnectorInternal
import code.util.Helper.MdcLoggable
import com.openbankproject.commons.model.BankId
import code.api.cache.CacheKey
import org.json4s._
import com.openbankproject.commons.util.JsonAliases._

import scala.concurrent.duration._

/**
  * Simple map of exchange rates.
  *
  * One pound -> X Euros etc.
  */
object fx extends MdcLoggable {

  val TTL = APIUtil.getPropsAsIntValue("code.fx.exchangeRate.cache.ttl.seconds", 0)

  // Rough exchange rates for sandboxes, used only when neither the bank (through its connector) nor a fallback rate file has a rate.
  // Each value is how many units of the currency one US dollar buys. Every other pair is worked out from these: one unit of A buys unitsPerUsd(B) / unitsPerUsd(A) of B.
  // Mid-market rates from open.er-api.com, and bitcoin from CoinGecko, on 16 December 2026. Pegged currencies use their official peg.
  // To add a currency, add one line. If it is not an ISO 4217 code, also make sure isValidCurrencyISOCode accepts it, otherwise the FX endpoints will refuse it.
  val unitsPerUsd: Map[String, Double] = Map(
    // Africa
    "NGN" -> 1386.72,             // Nigerian naira
    "KES" -> 130.313,             // Kenyan shilling
    "GHS" -> 11.9678,             // Ghanaian cedi
    "UGX" -> 4143.59,             // Ugandan shilling
    "TZS" -> 2695.48,             // Tanzanian shilling
    "RWF" -> 1481.86,             // Rwandan franc
    "ETB" -> 161.527,             // Ethiopian birr
    "ZAR" -> 17.6219,             // South African rand
    "EGP" -> 54.2436,             // Egyptian pound
    "MAD" -> 10.2519,             // Moroccan dirham
    "DZD" -> 139.627,             // Algerian dinar
    "TND" -> 3.10516,             // Tunisian dinar
    "ZMW" -> 21.702,              // Zambian kwacha
    "MWK" -> 1742.72,             // Malawian kwacha
    "BWP" -> 14.5672,             // Botswana pula
    "NAD" -> 17.6212,             // Namibian dollar
    "MZN" -> 63.716,              // Mozambican metical
    "AOA" -> 932.057,             // Angolan kwanza
    "XAF" -> 609.837,             // Central African CFA franc
    "XOF" -> 609.837,             // West African CFA franc
    // Caribbean and the Americas
    "USD" -> 1.0,                 // US dollar
    "CAD" -> 1.44221,             // Canadian dollar
    "MXN" -> 19.8744,             // Mexican peso
    "BRL" -> 5.78024,             // Brazilian real
    "XCD" -> 2.7,                 // East Caribbean dollar (pegged)
    "TTD" -> 6.76809,             // Trinidad and Tobago dollar
    "JMD" -> 158.985,             // Jamaican dollar
    "BBD" -> 2.0,                 // Barbados dollar (pegged)
    "BSD" -> 1.0,                 // Bahamian dollar (pegged)
    // Europe
    "EUR" -> 0.929738,            // Euro
    "GBP" -> 0.778859,            // Pound sterling
    "CHF" -> 0.868046,            // Swiss franc
    "SEK" -> 10.5409,             // Swedish krona
    "NOK" -> 10.0966,             // Norwegian krone
    "DKK" -> 6.96259,             // Danish krone
    "PLN" -> 4.14862,             // Polish zloty
    "CZK" -> 22.7941,             // Czech koruna
    "HUF" -> 342.364,             // Hungarian forint
    "TRY" -> 51.2733,             // Turkish lira
    "RUB" -> 82.9271,             // Russian rouble
    // Middle East
    "AED" -> 3.6725,              // UAE dirham (pegged)
    "SAR" -> 3.75,                // Saudi riyal (pegged)
    "QAR" -> 3.64,                // Qatari riyal (pegged)
    "KWD" -> 0.313308,            // Kuwaiti dinar
    "BHD" -> 0.376,               // Bahraini dinar (pegged)
    "OMR" -> 0.384497,            // Omani rial (pegged)
    "JOD" -> 0.709,               // Jordanian dinar (pegged)
    "ILS" -> 3.38089,             // Israeli new shekel
    // Asia and the Pacific
    "CNY" -> 6.70731,             // Chinese yuan
    "JPY" -> 161.876,             // Japanese yen
    "KRW" -> 1340.71,             // South Korean won
    "INR" -> 92.0782,             // Indian rupee
    "PKR" -> 276.841,             // Pakistani rupee
    "BDT" -> 125.033,             // Bangladeshi taka
    "IDR" -> 18432.5,             // Indonesian rupiah
    "PHP" -> 64.0009,             // Philippine peso
    "THB" -> 33.9641,             // Thai baht
    "MYR" -> 4.17974,             // Malaysian ringgit
    "VND" -> 26036.6,             // Vietnamese dong
    "SGD" -> 1.30012,             // Singapore dollar
    "HKD" -> 7.83419,             // Hong Kong dollar
    "AUD" -> 1.55339,             // Australian dollar
    "NZD" -> 1.86628,             // New Zealand dollar
    // Crypto-assets
    "XBT" -> 0.000022220247       // Bitcoin, under its ISO-style code (1 XBT = 45,004 USD)
  )

  // Every pair of currencies in unitsPerUsd, so one pound -> X euros etc. A currency to itself is 1.0.
  val fallbackExchangeRates: Map[String, Map[String, Double]] =
    unitsPerUsd.map { case (fromCurrency, fromPerUsd) =>
      fromCurrency -> unitsPerUsd.map { case (toCurrency, toPerUsd) =>
        toCurrency -> (if (fromCurrency == toCurrency) 1.0 else toPerUsd / fromPerUsd)
      }
    }
  
  
  def getFallbackExchangeRateCached(fromCurrency: String, toCurrency: String): Option[Double] = {
    val cacheKey = CacheKey("code.fx.fx", "getFallbackExchangeRateCached", fromCurrency, toCurrency)
    Caching.memoizeSyncWithProvider(Some(cacheKey))(TTL.seconds) {
      getFallbackExchangeRate(fromCurrency, toCurrency)
    }
  }
  def getFallbackExchangeRate(fromCurrency: String, toCurrency: String): Option[Double] = {
    case class ExchangeRate(
      code: String,
      alphaCode: String,
      numericCode: String,
      name: String,
      rate: Double,
      date: String,
      inverseRate: Double
    )
    implicit val formats = CustomJsonFormats.formats
    code.asset.CurrencyCodes.same(fromCurrency, toCurrency) match {
      case true => 
        Some(1)
      case false =>
        def loadResource(path: String): Option[String] =
          Option(getClass.getResourceAsStream(path))
            .map(is => scala.io.Source.fromInputStream(is, "UTF-8").mkString)
        val filename = s"/fallbackexchangerates/${fromCurrency.toLowerCase}.json"
        loadResource(filename) match {
          case Some(payload) =>
            val fxRate: ExchangeRate = (parse(payload) \ toCurrency.toLowerCase()).extractAs[ExchangeRate]
            Some(fxRate.rate)
          case None =>
            val filename2 = s"/fallbackexchangerates/${toCurrency.toLowerCase}.json"
            loadResource(filename2) match {
              case Some(payload) =>
                val fxRate: ExchangeRate = (parse(payload) \ fromCurrency.toLowerCase()).extractAs[ExchangeRate]
                Some(fxRate.inverseRate)
              case None =>
                logger.debug(s"getFallbackExchangeRate Could not find / load $filename2")
                None
            }
        }
    }
    
  }

  def getFallbackExchangeRate2nd(fromCurrency: String, toCurrency: String): Option[Double] = {
    if (code.asset.CurrencyCodes.same(fromCurrency, toCurrency)) {
      Some(1)
    } else {
      //logger.debug(s"fromAmount is $fromAmount, toCurrency is ${toCurrency}")
      val rate: Option[Double] = try {
        Some(fallbackExchangeRates.get(code.asset.CurrencyCodes.normalise(fromCurrency)).get(code.asset.CurrencyCodes.normalise(toCurrency)))
      }
      catch {
        case e: NoSuchElementException => None
      }
      rate
    }
  }

  /**
   * Converts an amount with an exchange rate and rounds the result to the decimal places of the
   * currency it is converted into: 3 for OMR, 2 for EUR, 0 for JPY. Rounding every currency to 2
   * places would lose the third decimal of an OMR, KWD or BHD amount.
   */
  def convert(amount: BigDecimal, exchangeRate: Option[Double], toCurrency: String): BigDecimal = {
    val result = amount * exchangeRate.get // TODO handle if None
    result.setScale(code.util.Helper.currencyDecimalPlaces(toCurrency), BigDecimal.RoundingMode.HALF_UP)
  }

  /** 
    * Exchange rate workflow:
    * 
    *                            1st try                                    2nd try                                    3rd try
                            +---------------+                +----------------------------------+              +----------------------+
       Get Exchange Rate    |               |  no match      |                                  |  no match    |                      |
      +-------------------->+    Connector  +--------------->+  resources/fallbackexchangerates +------------->+    hard coded Map    |
                            |               |                |         json files               |              |                      |
                            +-------+-------+                +------------------+---------------+              +----------+-----------+
                                    |                                           |                                         |
                                    | match                                     | match                                   | match
        CBS response                |                                           |                                         |
      <-----------------------------+                                           |                                         |
        OBP response                                                            |                                         |
      <-------------------------------------------------------------------------+                                         |
        OBP response                                                                                                      |
      <-------------------------------------------------------------------------------------------------------------------+

    */
  def exchangeRate(fromCurrency: String, toCurrency: String, bankId: Option[String], callContext: Option[CallContext]): Option[Double] = {
    bankId match {
      case None =>
        getFallbackExchangeRateCached(fromCurrency, toCurrency).orElse(getFallbackExchangeRate2nd(fromCurrency, toCurrency))
      case Some(id) =>
        LocalMappedConnectorInternal.getCurrentFxRateCached(BankId(id), fromCurrency, toCurrency, callContext).map(_.conversionValue).toOption match {
          case None =>
            getFallbackExchangeRateCached(fromCurrency, toCurrency).orElse(getFallbackExchangeRate2nd(fromCurrency, toCurrency))
          case exchangeRate => exchangeRate
        }
    }
  }
  

  def main (args: Array[String]): Unit = {
    logger.debug(s"exchangeRate(USD, EUR, None, None) = ${exchangeRate("USD", "EUR", None, None)}")
  }

}



