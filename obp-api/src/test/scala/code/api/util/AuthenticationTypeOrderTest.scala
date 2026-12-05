package code.api.util

import com.openbankproject.commons.util.{OBPEnumeration, ReflectUtils}
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/**
 * The order of the authentication types is part of the API: the first one is the example value in
 * the Resource Docs, and the Swagger and OpenAPI enums list them in this order.
 */
class AuthenticationTypeOrderTest extends AnyFlatSpec with Matchers {
  import AuthenticationType._

  private val declared = List(DirectLogin, GatewayLogin, DAuth, OAuth2_OIDC, OAuth2_OIDC_FAPI, Anonymous)

  "AuthenticationType.values" should "list the types in declaration order" in {
    AuthenticationType.values shouldBe declared
    AuthenticationType.example shouldBe DirectLogin
  }

  // Rendering an example reflects on the value itself, which only works once the reflective lookup
  // of the values has loaded the nested objects' symbols. A hand-written `values` skipped that and
  // made the v4.0.0 Resource Docs fail with a 500.
  it should "leave each value open to runtime reflection" in {
    AuthenticationType.values.foreach(v => noException should be thrownBy ReflectUtils.getType(v))
  }

  "OBPEnumeration.getValuesByClass" should "return the same order as AuthenticationType.values" in {
    OBPEnumeration.getValuesByClass(classOf[AuthenticationType]) shouldBe declared
  }
}
