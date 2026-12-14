package code.bankconnectors

import code.api.util.APIUtil.OBPReturnType
import code.api.util.CallContext
import com.openbankproject.commons.util.JavaTypes
import net.liftweb.common.{Box, Full}
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

case class RequiredFieldCheckTestResult(id: String)

trait RequiredFieldCheckTestMethods {
  def getPlain(): OBPReturnType[RequiredFieldCheckTestResult]
  def getBoxed(): OBPReturnType[Box[RequiredFieldCheckTestResult]]
  def getPair(): OBPReturnType[(RequiredFieldCheckTestResult, String)]
}

class RequiredFieldCheckTest extends AnyFlatSpec with Matchers {

  // The type of the value an OBPReturnType future holds: (T, Option[CallContext]).
  private def futureValueType(methodName: String) =
    JavaTypes.typeArg(classOf[RequiredFieldCheckTestMethods].getMethod(methodName).getGenericReturnType, 0)

  private val result = RequiredFieldCheckTestResult("id")
  private val callContext = Some(CallContext())

  "requiredFieldCheck" should "check the value of an OBPReturnType whose type argument is not a Box" in {
    val value = (result, callContext)
    requiredFieldCheck(value, futureValueType("getPlain")) shouldBe
      RequiredFieldsOf(value, List(result -> classOf[RequiredFieldCheckTestResult]), callContext, resultIsBox = false)
  }

  it should "check the content of an OBPReturnType of a Box" in {
    val value = (Full(result), callContext)
    requiredFieldCheck(value, futureValueType("getBoxed")) shouldBe
      RequiredFieldsOf(Full(result), List(result -> classOf[RequiredFieldCheckTestResult]), callContext,
        resultIsBox = true, pairWithCallContext = Some(callContext))
  }

  it should "check an OBPReturnType of a pair as a whole" in {
    val value = ((result, "x"), callContext)
    requiredFieldCheck(value, futureValueType("getPair")) shouldBe
      RequiredFieldsOf(value, List(value -> classOf[(_, _)]), None, resultIsBox = false)
  }
}
