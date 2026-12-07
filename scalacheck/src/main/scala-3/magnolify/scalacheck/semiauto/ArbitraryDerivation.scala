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

import magnolia1.*
import org.scalacheck.rng.Seed
import org.scalacheck.{Arbitrary, Gen}

import scala.annotation.nowarn
import scala.compiletime.*
import scala.deriving.Mirror

// We don't extend magnolia's Derivation here; it always calls join and split directly,
// but we need to pass them the Fallback found where the derivation is requested.
object ArbitraryDerivation extends CommonDerivation[Arbitrary] with SealedTraitDerivation:

  def join[T](caseClass: CaseClass[Arbitrary, T]): Arbitrary[T] =
    joinWithFallback(caseClass, Fallback.NoFallback)

  def split[T](sealedTrait: SealedTrait[Arbitrary, T]): Arbitrary[T] =
    splitWithFallback(sealedTrait, Fallback.NoFallback)

  def joinWithFallback[T](caseClass: CaseClass[Arbitrary, T], fallback: Fallback[T]): Arbitrary[T] =
    Arbitrary {
      Gen.lzy(Gen.sized { size =>
        if size >= 0 then
          Gen.resize(size - 1, caseClass.constructMonadic(_.typeclass.arbitrary)(using monadicGen))
        else fallback.get
      })
    }

  def splitWithFallback[T](
    sealedTrait: SealedTrait[Arbitrary, T],
    fallback: Fallback[T]
  ): Arbitrary[T] =
    Arbitrary {
      Gen.sized { size =>
        if size > 0 then
          Gen.resize(
            size - 1,
            Gen.oneOf(sealedTrait.subtypes.map(_.typeclass.arbitrary)).flatMap(identity)
          )
        else fallback.get
      }
    }

  inline def derivedMirror[A](using mirror: Mirror.Of[A]): Arbitrary[A] =
    // recursive types refer back to the instance being derived instead of expanding forever
    val ref = new SelfRef[Arbitrary[A]]
    @nowarn("msg=unused local definition")
    given Arbitrary[A] = Arbitrary(Gen.lzy(ref.value.arbitrary))
    ref.value = inline erasedValue[A] match
      // Prevent derivation of invalid seed via `Seed.apply(0, 0, 0, 0)`
      // https://github.com/typelevel/scalacheck/pull/674
      case _: Seed => Arbitrary(Arbitrary.arbLong.arbitrary.map(Seed(_))).asInstanceOf[Arbitrary[A]]
      case _       => derivedFromMirror[A](mirror)
    ref.value

  private inline def derivedFromMirror[A](mirror: Mirror.Of[A]): Arbitrary[A] =
    inline mirror match
      case sum: Mirror.SumOf[A] =>
        splitWithFallback(sealedTraitFromMirror(sum), summonInline[Fallback[A]])
      case product: Mirror.ProductOf[A] =>
        joinWithFallback(CaseClassDerivation.fromMirror(product), summonInline[Fallback[A]])

  inline def derived[A](using Mirror.Of[A]): Arbitrary[A] = derivedMirror[A]

  // like scala 2 magnolia, derive nested types missing an instance
  inline def apply[A](using Mirror.Of[A]): Arbitrary[A] =
    import NestedDerivation.nestedArbitrary
    derivedMirror[A]

  protected override inline def deriveSubtype[s](m: Mirror.Of[s]): Arbitrary[s] =
    derivedMirror[s](using m)

  private val monadicGen: Monadic[Gen] = new Monadic[Gen]:
    override def point[A](value: A): Gen[A] = Gen.const(value)
    override def map[A, B](from: Gen[A])(fn: A => B): Gen[B] = from.map(fn)
    override def flatMap[A, B](from: Gen[A])(fn: A => Gen[B]): Gen[B] = from.flatMap(fn)

  sealed trait Fallback[+T] extends Serializable:
    def get: Gen[T]

  object Fallback:

    object NoFallback extends Fallback[Nothing]:
      override def get: Gen[Nothing] = Gen.fail

    def apply[T](g: Gen[T]): Fallback[T] = new Fallback[T]:
      override def get: Gen[T] = g

    def apply[T](v: T): Fallback[T] = Fallback[T](Gen.const(v))
    def apply[T](using arb: Arbitrary[T]): Fallback[T] = Fallback[T](arb.arbitrary)

    given defaultFallback[T]: Fallback[T] = NoFallback
