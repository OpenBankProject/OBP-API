package code.bankconnectors

import code.api.util.CustomJsonFormats
import code.bankconnectors.rabbitmq.RabbitMQConnector_vOct2024
import code.setup.ServerSetup
import com.github.plokhotnyuk.jsoniter_scala.core.{readFromString, writeToString}
import com.openbankproject.commons.util.EnumValue
import com.openbankproject.commons.util.JsonCodecs
import net.liftweb.common.Empty
import org.json4s._
import org.json4s.native.JsonMethods.{compact, parse, render}
import org.json4s.native.Serialization.write

import java.lang.reflect.{Modifier, ParameterizedType, Type}
import scala.reflect.{ClassTag, ManifestFactory}
import scala.util.Try

/**
 * The connector writes its messages and reads the adapters' answers with the jsoniter-scala codecs of obp-commons (JsonCodecs). These scenarios hold them to what json4s writes and reads with the formats the connector used before, for every message doc.
 */
class ConnectorJsonTest extends ServerSetup {

  override implicit val formats: Formats = CustomJsonFormats.nullTolerateFormats

  private lazy val messageDocs = RabbitMQConnector_vOct2024.messageDocs.toList
  private lazy val outBoundExamples: List[Product] = messageDocs.map(_.exampleOutboundMessage).distinctBy(_.getClass)
  private lazy val inBoundExamples: List[Product] = messageDocs.map(_.exampleInboundMessage).distinctBy(_.getClass)

  // The differences between two JSON values, by path. The order of the fields does not matter.
  private def differences(path: String, expected: JValue, actual: JValue): List[String] = (expected, actual) match {
    case (JObject(expectedFields), JObject(actualFields)) =>
      val expectedByName = expectedFields.toMap
      val actualByName = actualFields.toMap
      (expectedByName.keySet ++ actualByName.keySet).toList.sorted.flatMap { name =>
        differences(s"$path.$name", expectedByName.getOrElse(name, JNothing), actualByName.getOrElse(name, JNothing))
      }
    case (JArray(expectedItems), JArray(actualItems)) if expectedItems.size == actualItems.size =>
      expectedItems.zip(actualItems).zipWithIndex.flatMap { case ((e, a), index) => differences(s"$path[$index]", e, a) }
    case (e, a) if e == a => Nil
    case _ => List(path)
  }

  private def sameJson(expected: String, actual: String): List[String] = differences("", parse(expected), parse(actual))

  // Each message with one field left out, and with a number sent for one text field, as a careless adapter might answer.
  private def adapterStyleChanges(value: JValue): List[JValue] = value match {
    case JObject(fields) =>
      fields.indices.toList.flatMap { index =>
        val (name, child) = fields(index)
        val leftOut = JObject(fields.patch(index, Nil, 1))
        val numberForText = child match {
          case JString(_) => List(JObject(fields.updated(index, name -> JInt(42))))
          case _ => Nil
        }
        leftOut :: numberForText ::: adapterStyleChanges(child).map(changed => JObject(fields.updated(index, name -> changed)))
      }
    case JArray(first :: rest) => adapterStyleChanges(first).map(changed => JArray(changed :: rest))
    case _ => Nil
  }

  // The obp-commons case classes that a class's constructor parameters hold, directly or in a type argument.
  private def containedClasses(clazz: Class[_]): List[Class[_]] = {
    def classesOf(parameterType: Type): List[Class[_]] = parameterType match {
      case parameterized: ParameterizedType => parameterized.getActualTypeArguments.toList.flatMap(classesOf) ++ classesOf(parameterized.getRawType)
      case c: Class[_] if c.getName.startsWith("com.openbankproject.commons.") && classOf[Product].isAssignableFrom(c) && !Modifier.isAbstract(c.getModifiers) && !classOf[EnumValue].isAssignableFrom(c) && !c.getName.endsWith("$") => List(c)
      case _ => Nil
    }
    clazz.getConstructors.maxBy(_.getParameterCount).getGenericParameterTypes.toList.flatMap(classesOf)
  }

  Feature("The connector's JSON") {

    Scenario("every message, and every class a message holds, has a codec in its companion object") {
      // A class without one would be derived inside the codec of the class that holds it, and could not write null.
      val messageClasses = (outBoundExamples ++ inBoundExamples).map(_.getClass)
      val reachable = scala.collection.mutable.LinkedHashSet[Class[_]]()
      def visit(clazz: Class[_]): Unit = if (reachable.add(clazz)) containedClasses(clazz).foreach(visit)
      messageClasses.foreach(visit)
      val withoutCodec = reachable.toList.filter(clazz => JsonCodecs.forClass(clazz).isEmpty).map(_.getName)
      withoutCodec shouldBe Nil
    }

    Scenario("every message doc example is written as json4s writes it, and read back as json4s reads it") {
      (outBoundExamples ++ inBoundExamples).foreach { example =>
        val codec = JsonCodecs.forClass(example.getClass).get
        val json4sJson = write(example)
        withClue(example.getClass.getSimpleName + " written: ")(sameJson(json4sJson, writeToString[AnyRef](example.asInstanceOf[AnyRef])(codec)) shouldBe Nil)
        val readBack = readFromString[AnyRef](json4sJson)(codec)
        withClue(example.getClass.getSimpleName + " read: ")(sameJson(json4sJson, write(readBack)) shouldBe Nil)
      }
    }

    Scenario("an OutBound message with any one argument null is written as json4s writes it") {
      outBoundExamples.foreach { example =>
        val constructor = example.getClass.getConstructors.maxBy(_.getParameterCount)
        val args = example.productIterator.toArray
        args.indices.filter(index => !constructor.getParameterTypes()(index).isPrimitive && !args(index).isInstanceOf[Option[?]]).foreach { index =>
          val withNull = constructor.newInstance(args.updated(index, null).map(_.asInstanceOf[AnyRef]): _*).asInstanceOf[AnyRef]
          val written = writeToString[AnyRef](withNull)(JsonCodecs.forClass(example.getClass).get)
          withClue(s"${example.getClass.getSimpleName} with argument $index null: ")(sameJson(write(withNull), written) shouldBe Nil)
        }
      }
    }

    Scenario("an answer that does not follow its message doc is read as before, unless connector.is_strict is true") {
      // A missing field that its class gives a default gets that default now, where json4s gave null. These are the only ones.
      val defaultsInsteadOfNull = Set(".inboundAdapterCallContext.correlationId", ".data.bankRoutings")
      var answersRead, rejectedWhenStrict = 0
      inBoundExamples.foreach { example =>
        val clazz = example.getClass
        val tag = ClassTag[AnyRef](clazz)
        val manifest = ManifestFactory.classType[AnyRef](clazz)
        (parse(write(example)) :: adapterStyleChanges(parse(write(example)))).foreach { answer =>
          answersRead += 1
          val answerJson = compact(render(answer))
          val before = Try(answer.extract(formats, manifest)).toOption
          setPropsValues("connector.is_strict" -> "false")
          val now = Connector.extractAdapterResponse[AnyRef](answerJson, Empty, clazz.getSimpleName)(using tag).toOption
          setPropsValues("connector.is_strict" -> "true")
          val strict = Connector.extractAdapterResponse[AnyRef](answerJson, Empty, clazz.getSimpleName)(using tag).toOption
          withClue(s"${clazz.getSimpleName}, $answerJson: ") {
            now.isDefined shouldBe before.isDefined
            for (b <- before; n <- now) differences("", parse(write(b)), parse(write(n))).filterNot(path => defaultsInsteadOfNull(path.replaceAll("""\[\d+\]""", ""))) shouldBe Nil
            for (s <- strict; n <- now) differences("", parse(write(n)), parse(write(s))) shouldBe Nil
          }
          if (strict.isEmpty) rejectedWhenStrict += 1
        }
      }
      answersRead should be > inBoundExamples.size
      rejectedWhenStrict should be > 0
    }
  }
}
