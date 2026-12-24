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

package code.api.util

import code.api.APIFailureNewStyle
import code.setup.PropsReset
import org.scalatest.Tag
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers

import java.util.Locale

/**
 * This suite checks how the default locale is found. Every error answer asks for it, so it must
 * follow the `default_locale` prop and must also be cheap to read.
 */
class DefaultLocaleTest extends AnyFeatureSpec with Matchers with PropsReset {

  object DefaultLocale extends Tag("DefaultLocale")

  private def millisecondsFor(calls: Int)(call: => Any): Long = {
    call // the first call may load classes and the locale itself
    val start = System.nanoTime()
    (1 to calls).foreach(_ => call)
    (System.nanoTime() - start) / 1000000
  }

  Feature("The default locale follows the default_locale prop") {

    Scenario("it accepts an underscore and a hyphen, and follows a change of the prop", DefaultLocale) {
      setPropsValues("default_locale" -> "es_ES")
      I18NUtil.getDefaultLocale() should equal(new Locale("es", "ES"))
      setPropsValues("default_locale" -> "zh-CN")
      I18NUtil.getDefaultLocale() should equal(new Locale("zh", "CN"))
      setPropsValues("default_locale" -> "en_GB")
      I18NUtil.getDefaultLocale() should equal(Locale.UK)
    }

    Scenario("a locale that Java does not know is still returned", DefaultLocale) {
      setPropsValues("default_locale" -> "notalocale")
      I18NUtil.getDefaultLocale() should equal(new Locale("notalocale"))
    }
  }

  Feature("Reading the default locale is cheap") {

    Scenario("1000 reads take less than a second", DefaultLocale) {
      val taken = millisecondsFor(1000)(I18NUtil.getDefaultLocale())
      withClue(s"1000 reads took $taken ms: ")(taken should be < 1000L)
    }

    Scenario("1000 error messages without a locale parameter take less than a second", DefaultLocale) {
      val failure = APIFailureNewStyle(ErrorMessages.InvalidJsonFormat, 400, None)
      val taken = millisecondsFor(1000)(failure.translatedErrorMessage)
      withClue(s"1000 error messages took $taken ms: ")(taken should be < 1000L)
      failure.translatedErrorMessage should equal(ErrorMessages.InvalidJsonFormat)
    }
  }
}
