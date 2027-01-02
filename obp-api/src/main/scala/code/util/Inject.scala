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

package code.util

/**
 * Hands out a provider, such as a connector or a store. `vend` returns what the builder builds, each time it
 * is asked, so a builder that reads props follows them. A test swaps the provider with `default.set`, or with
 * `doWith` for one block on one thread.
 *
 * It replaces Lift's SimpleInjector, whose Inject needed a Manifest of the provider type at every use.
 */
class Inject[T](build: () => T) {

  object default {
    @volatile private var current: () => T = build

    /** Use this provider from now on. It is read again at each `vend`. */
    def set(provider: => T): Unit = current = () => provider

    def vend: T = current()
  }

  private val onThisThread = new ThreadLocal[Option[T]] {
    override def initialValue(): Option[T] = None
  }

  /** Use this provider while the block runs, on this thread only, as Lift's doWith did. */
  def doWith[A](provider: T)(block: => A): A = {
    val before = onThisThread.get
    onThisThread.set(Some(provider))
    try block finally onThisThread.set(before)
  }

  def vend: T = onThisThread.get.getOrElse(default.vend)
}
