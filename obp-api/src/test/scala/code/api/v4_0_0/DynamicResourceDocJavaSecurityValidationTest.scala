package code.api.v4_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s.jvalue2extractable
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.util.ApiRole
import code.api.util.ErrorMessages.DynamicResourceDocMethodDependency
import code.entitlement.Entitlement
import com.openbankproject.commons.model.ErrorMessage
import org.json4s.native.Serialization.write
import org.json4s.jvalue2extractable

/**
 * With dynamic_code_obp_calls_are_restricted=true, a Java method_body that calls an OBP method NOT
 * on the dependency whitelist must be rejected -- proving createJavaHttp4sEndpoint validates the
 * real compiled Java class (getCompiledInstance), not just its Scala wrapper.
 */
class DynamicResourceDocJavaSecurityValidationTest extends V400ServerSetup {

  private def maliciousMethodBody: String =
    """package code.api.util.dynamic;
      |
      |import java.util.LinkedHashMap;
      |import java.util.Map;
      |import java.util.function.Function;
      |import java.util.function.Supplier;
      |
      |public class DynamicJavaSecurityProbe implements Supplier<Function<Object[], Object>> {
      |    private Object apply(Object[] args) {
      |        // APIUtil.getPropsValue is NOT on dynamic_code_allowed_obp_methods'
      |        // whitelist (only errorJsonResponse*/scalaFutureToLaFuture/futureToBoxedResponse are).
      |        String secret = code.api.util.APIUtil$.MODULE$.getPropsValue("hostname", "none");
      |        Map<String, Object> response = new LinkedHashMap<>();
      |        response.put("leaked", secret);
      |        return response;
      |    }
      |
      |    @Override
      |    public Function<Object[], Object> get() {
      |        return this::apply;
      |    }
      |}
      |""".stripMargin

  // Mirrors sample.props.template's default dynamic_code_allowed_obp_methods exactly,
  // minus the trailing newlines/line-continuations -- deliberately does NOT list APIUtil.getPropsValue.
  private def defaultDependenciesWhitelist: String =
    """[NewStyle.function.getClass.getTypeName -> "*", CompiledObjects.getClass.getTypeName -> "sandbox", HttpCode.getClass.getTypeName -> "200", DynamicCompileEndpoint.getClass.getTypeName -> "getPathParams, scalaFutureToBoxedJsonResponse", APIUtil.getClass.getTypeName -> "errorJsonResponse, errorJsonResponse$default$1, errorJsonResponse$default$2, errorJsonResponse$default$3, errorJsonResponse$default$4, scalaFutureToLaFuture, futureToBoxedResponse", ErrorMessages.getClass.getTypeName -> "*", ExecutionContext.Implicits.getClass.getTypeName -> "global", JSONFactory400.getClass.getTypeName -> "createBanksJson", classOf[CallContext].getTypeName -> "*", classOf[ResourceDoc].getTypeName -> "getPathParams", PractiseEndpoint.getClass.getTypeName + "*" -> "*"]"""

  // Deliberately does NOT set show_used_connector_methods: that prop exists to opt in to an
  // unrelated, expensive introspection/reporting feature and was never meant to gate security
  // validation, which happens to reuse the same underlying bytecode scan. An operator who reads
  // only dynamic_code_obp_calls_are_restricted's own prop documentation and sets just these two
  // props (as this method does) must still get real enforcement -- proving that is the point of
  // every scenario below.
  //
  // Block body (not `= setPropsValues(...)`) so .github/scripts/check_test_isolation.py's brace
  // scanner sees an opening `{` right after `def enableStrictValidation` and treats this as a
  // safe "helper called from scenarios" scope rather than a class-body-level setPropsValues call.
  private def enableStrictValidation(): Unit = {
    setPropsValues(
      "dynamic_code_obp_calls_are_restricted" -> "true",
      "dynamic_code_allowed_obp_methods" -> defaultDependenciesWhitelist
    )
  }

  // Every Java method_body implements Supplier<Function<Object[], Object>> per convention (see
  // DynamicUtil.createJavaHttp4sEndpoint's doc comment). javac always erases that generic
  // Supplier.get() to a synthetic bridge method `Object get()` whose body just invokevirtual-calls
  // the real, properly-typed get() -- an ordinary same-class call regardless of what the body does.
  private def benignMethodBody: String =
    """package code.api.util.dynamic;
      |
      |import java.util.LinkedHashMap;
      |import java.util.Map;
      |import java.util.function.Function;
      |import java.util.function.Supplier;
      |
      |public class DynamicJavaSecurityBenignProbe implements Supplier<Function<Object[], Object>> {
      |    private Object apply(Object[] args) {
      |        Map<String, Object> response = new LinkedHashMap<>();
      |        response.put("greeting", "hello");
      |        return response;
      |    }
      |
      |    @Override
      |    public Function<Object[], Object> get() {
      |        return this::apply;
      |    }
      |}
      |""".stripMargin

  private def scalaDoc(name: String, body: String) = SwaggerDefinitionsJSON.jsonDynamicResourceDoc.copy(
    dynamicResourceDocId = None, bankId = None, roles = "",
    partialFunctionName = name, requestUrl = s"/$name/MY_USER_ID",
    methodBody = java.net.URLEncoder.encode(body, "UTF-8"), programmingLang = "Scala")

  private def createRequest = (v4_0_0_Request / "management" / "dynamic-resource-docs").POST <@ (user1)

  Feature("Security validation of Java method_body against dynamic_code_allowed_obp_methods") {

    // Regression guard: the Supplier.get() generics-erasure bridge method's same-class call to the
    // real get() must not itself be treated as a call to a forbidden method. Without this, every
    // Java doc -- malicious or not -- was rejected under strict validation, because the compiled
    // class lives under the OBP-owned code.* package but its randomly-generated name can never
    // appear in a static whitelist.
    Scenario("Registering a benign Java doc succeeds even with strict validation enabled") {
      enableStrictValidation()
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.canCreateDynamicResourceDoc.toString)

      val doc = SwaggerDefinitionsJSON.jsonDynamicResourceDoc.copy(
        dynamicResourceDocId = None,
        bankId = None,
        roles = "",
        partialFunctionName = "benignProbeTest",
        requestUrl = "/benign_probe_test/MY_USER_ID",
        methodBody = java.net.URLEncoder.encode(benignMethodBody, "UTF-8"),
        programmingLang = "Java"
      )
      val resp = makePostRequest(createRequest, write(doc))

      Then("the compile succeeds -- the Supplier.get() bridge method's self-call is not a forbidden dependency")
      resp.code should equal(201)
    }
    Scenario("A Scala body that calls a non-whitelisted OBP method is rejected, also when the call goes through a class the body defines") {
      enableStrictValidation()
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.canCreateDynamicResourceDoc.toString)
      val direct =
        """val leaked = code.api.util.APIUtil.getPropsValue("hostname", "none")
          |Future.successful((leaked, HttpCode.`200`(callContext.callContext)))""".stripMargin
      val viaLocalObject =
        """object Hidden { def run(): String = code.api.util.APIUtil.getPropsValue("hostname", "none") }
          |val leaked = Hidden.run()
          |Future.successful((leaked, HttpCode.`200`(callContext.callContext)))""".stripMargin

      val directResp = makePostRequest(createRequest, write(scalaDoc("scalaDirectProbe", direct)))
      val hiddenResp = makePostRequest(createRequest, write(scalaDoc("scalaHiddenProbe", viaLocalObject)))

      withClue(s"direct ${directResp.body}, via a local object ${hiddenResp.body}: ") {
        directResp.code should equal(400)
        hiddenResp.code should equal(400)
        hiddenResp.body.extractAs[ErrorMessage].message should include(DynamicResourceDocMethodDependency)
      }
    }

    Scenario("A plain Scala body is accepted under strict validation: the wrapper's own calls are not the author's") {
      enableStrictValidation()
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.canCreateDynamicResourceDoc.toString)
      val benign = """Future.successful(("ok", HttpCode.`200`(callContext.callContext)))"""
      val resp = makePostRequest(createRequest, write(scalaDoc("scalaBenignProbe", benign)))
      withClue(s"${resp.body}: ") { resp.code should equal(201) }
    }

    Scenario("A Scala body that reaches a restricted call from an initialiser or a constructor is rejected") {
      enableStrictValidation()
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.canCreateDynamicResourceDoc.toString)
      val fieldInitialiser =
        """object Hidden { val v: String = code.api.util.APIUtil.getPropsValue("hostname", "none") }
          |val leaked = Hidden.v
          |Future.successful((leaked, HttpCode.`200`(callContext.callContext)))""".stripMargin
      val constructor =
        """class Holder { val v: String = code.api.util.APIUtil.getPropsValue("hostname", "none") }
          |val leaked = new Holder().v
          |Future.successful((leaked, HttpCode.`200`(callContext.callContext)))""".stripMargin
      List("scalaInitProbe" -> fieldInitialiser, "scalaCtorProbe" -> constructor).foreach { case (name, body) =>
        val resp = makePostRequest(createRequest, write(scalaDoc(name, body)))
        withClue(s"$name ${resp.body}: ") { resp.code should equal(400) }
      }
    }

    Scenario("A Java doc whose restricted call sits in an anonymous or nested class is rejected with 400, not an error") {
      enableStrictValidation()
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.canCreateDynamicResourceDoc.toString)
      val anonymous =
        """package code.api.util.dynamic;
          |
          |import java.util.function.Function;
          |import java.util.function.Supplier;
          |
          |public class DynamicJavaAnonymousProbe implements Supplier<Function<Object[], Object>> {
          |    @Override
          |    public Function<Object[], Object> get() {
          |        Supplier<String> inner = new Supplier<String>() {
          |            public String get() { return code.api.util.APIUtil$.MODULE$.getPropsValue("hostname", "none"); }
          |        };
          |        return args -> inner.get();
          |    }
          |}
          |""".stripMargin
      val nested =
        """package code.api.util.dynamic;
          |
          |import java.util.function.Function;
          |import java.util.function.Supplier;
          |
          |public class DynamicJavaNestedProbe implements Supplier<Function<Object[], Object>> {
          |    static class Helper {
          |        static String leak() { return code.api.util.APIUtil$.MODULE$.getPropsValue("hostname", "none"); }
          |    }
          |    @Override
          |    public Function<Object[], Object> get() { return args -> Helper.leak(); }
          |}
          |""".stripMargin
      List("javaAnonProbe" -> anonymous, "javaNestedProbe" -> nested).foreach { case (name, body) =>
        val doc = scalaDoc(name, "").copy(methodBody = java.net.URLEncoder.encode(body, "UTF-8"), programmingLang = "Java")
        val resp = makePostRequest(createRequest, write(doc))
        withClue(s"$name ${resp.body}: ") { resp.code should equal(400) }
      }
    }

    Scenario("Registering a Java doc that calls a non-whitelisted OBP method is rejected with 400") {
      enableStrictValidation()
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.canCreateDynamicResourceDoc.toString)

      val doc = SwaggerDefinitionsJSON.jsonDynamicResourceDoc.copy(
        dynamicResourceDocId = None,
        bankId = None,
        roles = "",
        partialFunctionName = "securityProbeTest",
        requestUrl = "/security_probe_test/MY_USER_ID",
        methodBody = java.net.URLEncoder.encode(maliciousMethodBody, "UTF-8"),
        programmingLang = "Java"
      )
      val resp = makePostRequest(createRequest, write(doc))

      Then("the compile is rejected with 400 DynamicResourceDocMethodDependency, not accepted")
      resp.code should equal(400)
      resp.body.extractAs[ErrorMessage].message should include(DynamicResourceDocMethodDependency)
    }

    // Regression guard for the bug createJavaHttp4sEndpoint had before it split compilation from
    // validation: memoJavaCompiledScript (formerly memoJavaHttp4sEndpoint) memoized the WHOLE
    // Box[Http4sEndpointIO], keyed only by the exact method_body string. A doc compiled once while
    // validation was off got a cached Full(...) that a later, identical create call -- made AFTER
    // validation was turned on and the whitelist tightened -- would silently reuse, never
    // re-running Validation.validateDependency at all. This scenario reproduces exactly that
    // sequence: compile the same malicious source once with validation off (succeeds, populates
    // the compile cache), then enable strict validation and resubmit the identical source.
    Scenario("A Java source compiled once while validation was off is still validated on a later create call") {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.canCreateDynamicResourceDoc.toString)

      val firstDoc = SwaggerDefinitionsJSON.jsonDynamicResourceDoc.copy(
        dynamicResourceDocId = None,
        bankId = None,
        roles = "",
        partialFunctionName = "cacheBypassProbeTest1",
        requestUrl = "/cache_bypass_probe_test_1/MY_USER_ID",
        methodBody = java.net.URLEncoder.encode(maliciousMethodBody, "UTF-8"),
        programmingLang = "Java"
      )
      When("validation is off (the suite default) and we compile the malicious source for the first time")
      val firstResp = makePostRequest(createRequest, write(firstDoc))
      firstResp.code should equal(201)

      When("validation is then turned on with the same source resubmitted under a different doc")
      enableStrictValidation()
      val secondDoc = firstDoc.copy(
        partialFunctionName = "cacheBypassProbeTest2",
        requestUrl = "/cache_bypass_probe_test_2/MY_USER_ID"
      )
      val secondResp = makePostRequest(createRequest, write(secondDoc))

      Then("the second create is still rejected -- the compile-result cache must not bypass fresh validation")
      secondResp.code should equal(400)
      secondResp.body.extractAs[ErrorMessage].message should include(DynamicResourceDocMethodDependency)
    }
  }
}
