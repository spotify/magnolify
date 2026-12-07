/*
 * Copyright 2026 Spotify AB
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package magnolify.scalacheck.semiauto

import org.scalacheck.{Arbitrary, Cogen}

import scala.compiletime.uninitialized
import scala.deriving.Mirror
import scala.util.NotGiven

// Imported inside semiauto derivation, so nested types missing an instance are derived like scala 2 magnolia.
// The import is nested deeper than the call site and would otherwise win over user provided instances:
// only kick in when no other instance can be found.
object NestedDerivation:
  inline implicit def nestedArbitrary[T](using Mirror.Of[T], NotGiven[Arbitrary[T]]): Arbitrary[T] =
    ArbitraryDerivation.derivedMirror[T]

  inline implicit def nestedCogen[T](using Mirror.Of[T], NotGiven[Cogen[T]]): Cogen[T] =
    CogenDerivation.recursive[T]

// Holds the instance being derived, so recursive types can refer back to it.
// A local lazy val would be lifted to a method of the enclosing class,
// capturing it and breaking serialization of the derived instance.
final class SelfRef[T] extends Serializable:
  var value: T = uninitialized
