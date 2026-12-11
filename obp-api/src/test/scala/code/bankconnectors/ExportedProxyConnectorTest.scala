package code.bankconnectors

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import java.lang.reflect.{InvocationHandler, Method}

/**
 * The connector endpoint matches the fields of a request body with the parameter names of a connector method.
 * The internal and proxy connectors are subclasses that ByteBuddy generates, so their methods must keep the
 * parameter names and generic types of the Connector methods they override.
 */
class ExportedProxyConnectorTest extends AnyFlatSpec with Matchers {

  private val handler: InvocationHandler = (_: AnyRef, _: Method, _: Array[AnyRef]) => null
  private val proxy = ConnectorProxy.create(handler)
  private val exported = new ConnectorEndpoints.ExportedConnector(proxy)

  "A ByteBuddy connector" should "keep the parameter names and types of the Connector methods" in {
    val connectorMethods = classOf[Connector].getDeclaredMethods.toList
      .filter(it => it.getParameterCount > 0 && !it.getName.contains("$") &&
        java.lang.reflect.Modifier.isPublic(it.getModifiers) && !java.lang.reflect.Modifier.isStatic(it.getModifiers))
    connectorMethods.size should be > 100
    connectorMethods.foreach { method =>
      val generated = proxy.getClass.getMethod(method.getName, method.getParameterTypes: _*)
      withClue(method.getName) {
        generated.getParameters.map(_.getName).toList shouldBe method.getParameters.map(_.getName).toList
        generated.getGenericParameterTypes.map(_.getTypeName).toList shouldBe method.getGenericParameterTypes.map(_.getTypeName).toList
      }
    }
  }

  "The exported internal connector" should "find a method from the fields of a body" in {
    val body = com.openbankproject.commons.util.JsonAliases.parse("""{"bankId": {"value": "bank-x"}}""")
    exported.getMethod("getBank", body).map(_.getName) shouldBe Some("getBank")
  }
}
