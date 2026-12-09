package code.api.util

import com.openbankproject.commons.util.OBPEnumeration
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

  "OBPEnumeration.getValuesByClass" should "return the same order as AuthenticationType.values" in {
    OBPEnumeration.getValuesByClass(classOf[AuthenticationType]) shouldBe declared
  }
}
