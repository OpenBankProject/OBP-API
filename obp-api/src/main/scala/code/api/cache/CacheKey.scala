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
package code.api.cache

/**
 * The key a memoized method passes to Caching, built from the method's owner, its name and the
 * arguments the cached value depends on.
 *
 * It renders as "(owner,method,arg1_arg2_...)". That is the shape the com.tesobe
 * CacheKeyFromArguments macro produced, so keys stored before the macro was removed are still
 * found, the invalidation patterns such as "*getMethodRoutings*" still match, and Caching's
 * Telemetry label still reads "owner.method".
 *
 * Pass every argument the cached value depends on, and nothing that is unique to one request,
 * such as a CallContext: that would make every call a miss.
 */
object CacheKey {
  def apply(owner: String, method: String, arguments: Any*): String =
    s"($owner,$method,${arguments.mkString("_")})"
}
