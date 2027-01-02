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

package code.api.v5_1_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.{postAgentJsonV510, putAgentJsonV510}
import code.api.util.ErrorMessages.{AgentAccountLinkNotFound, AgentNotFound, BankNotFound, UserHasMissingRoles, AuthenticatedUserIsRequired}
import code.api.v5_1_0.Http4s510.Implementations5_1_0
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.{canUpdateAgentStatusAtAnyBank, canUpdateAgentStatusAtOneBank}
import code.customer.agent.AgentX
import code.customeraccountlinks.CustomerAccountLinkX
import code.entitlement.Entitlement

import scala.concurrent.Await
import scala.concurrent.duration.Duration

class AgentTest extends V510ServerSetup {
  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v5_1_0.toString)
  object CreateAgent extends Tag(nameOf(Implementations5_1_0.createAgent))
  object UpdateAgentStatus extends Tag(nameOf(Implementations5_1_0.updateAgentStatus))
  object GetAgent extends Tag(nameOf(Implementations5_1_0.getAgent))
  object GetAgents extends Tag(nameOf(Implementations5_1_0.getAgents))

  Feature(s"test all endpoints") {
    Scenario(s"We will test all endpoints logins", CreateAgent, UpdateAgentStatus,GetAgent, GetAgents, VersionOfApi) {
      val request = (v5_1_0_Request / "banks" / "BANK_ID" / "agents").POST
      val response = makePostRequest(request, write(postAgentJsonV510))
      response.code should equal(401)
      response.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
      
      {
        val request = (v5_1_0_Request / "banks" / "BANK_ID" / "agents"/ "agentId").PUT
        val response = makePutRequest(request, write(putAgentJsonV510))
        response.code should equal(401)
        response.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired) 
      }
      
      {
        val request = (v5_1_0_Request / "banks" / "BANK_ID" / "agents").GET
        val response = makeGetRequest(request)
        response.code should equal(404)
        response.body.extractAs[ErrorMessage].message contains (BankNotFound) shouldBe(true) 
      }
      
      {
        val request = (v5_1_0_Request / "banks" / "BANK_ID" / "agents"/"agentId").GET
        val response = makeGetRequest(request)
        response.code should equal(401)
        response.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired) 
      }
    }
    Scenario(s"We will test all endpoints wrong Bankid", CreateAgent, UpdateAgentStatus,GetAgent, GetAgents, VersionOfApi) {
      val request = (v5_1_0_Request / "banks" / "BANK_ID" / "agents").POST <@ (user1)
      val response = makePostRequest(request, write(postAgentJsonV510))
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message contains (BankNotFound) shouldBe(true)

      {
        val request = (v5_1_0_Request / "banks" / "BANK_ID" / "agents"/ "agentId").PUT <@ (user1)
        val response = makePutRequest(request, write(putAgentJsonV510))
        response.code should equal(404)
        response.body.extractAs[ErrorMessage].message contains (BankNotFound) shouldBe(true)
      }
      
      {
        val request = (v5_1_0_Request / "banks" / "BANK_ID" / "agents").GET <@ (user1)
        val response = makeGetRequest(request)
        response.code should equal(404)
        response.body.extractAs[ErrorMessage].message contains (BankNotFound) shouldBe(true) 
      }
      
      {
        val request = (v5_1_0_Request / "banks" / "BANK_ID" / "agents"/"agentId").GET <@ (user1)
        val response = makeGetRequest(request)
        response.code should equal(404)
        response.body.extractAs[ErrorMessage].message contains (BankNotFound) shouldBe(true)
      }
    }
    
    Scenario(s"We will test all endpoints roles", UpdateAgentStatus) {
      val bankId =testBankId1.value
      val bankId2 =testBankId2.value
      val request = (v5_1_0_Request / "banks" / bankId / "agents").POST  <@ (user1) 
      val response = makePostRequest(request, write(postAgentJsonV510))
      response.code should equal(201)
      val agentId = response.body.extractAs[AgentJsonV510].agent_id
      
      {
        val request = (v5_1_0_Request / "banks" / bankId / "agents"/ agentId).PUT <@user1
        val response = makePutRequest(request, write(putAgentJsonV510))
        response.code should equal(403)
        response.body.extractAs[ErrorMessage].message contains UserHasMissingRoles shouldBe(true)
      }

      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canUpdateAgentStatusAtOneBank.toString)

      {
        val request = (v5_1_0_Request / "banks" / bankId / "agents"/ agentId).PUT <@user1
        val response = makePutRequest(request, write(putAgentJsonV510))
        response.code should equal(200)
      }

      {
        val request = (v5_1_0_Request / "banks" / bankId2 / "agents"/ agentId).PUT <@user1
        val response = makePutRequest(request, write(putAgentJsonV510))
        response.code should equal(403)
        response.body.extractAs[ErrorMessage].message contains UserHasMissingRoles shouldBe(true)
      }
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canUpdateAgentStatusAtAnyBank.toString)

      {
        val request = (v5_1_0_Request / "banks" / bankId / "agents"/ agentId).PUT <@user1
        val response = makePutRequest(request, write(putAgentJsonV510))
        response.code should equal(200)
      }

      // the bank in the path must be the agent's own, whichever Role is used
      {
        val request = (v5_1_0_Request / "banks" / bankId2 / "agents"/ agentId).PUT <@user1
        val response = makePutRequest(request, write(putAgentJsonV510))
        response.code should equal(404)
        response.body.extractAs[ErrorMessage].message contains AgentNotFound shouldBe(true)
      }
    }

    Scenario("We will update the status of an agent of another bank", UpdateAgentStatus, VersionOfApi) {
      val request = (v5_1_0_Request / "banks" / testBankId2.value / "agents").POST <@ (user1)
      val response = makePostRequest(request, write(postAgentJsonV510))
      response.code should equal(201)
      val agentId = response.body.extractAs[AgentJsonV510].agent_id
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, canUpdateAgentStatusAtOneBank.toString)

      When("We update the agent through a bank that is not its own")
      val requestPut = (v5_1_0_Request / "banks" / testBankId1.value / "agents" / agentId).PUT <@ (user1)
      val responsePut = makePutRequest(requestPut, write(putAgentJsonV510))
      Then("We should get a 404")
      responsePut.code should equal(404)
      responsePut.body.extractAs[ErrorMessage].message contains AgentNotFound shouldBe(true)
      And("The agent is unchanged")
      val stored = AgentX.agentProvider.vend.getAgentByAgentId(agentId).openOrThrowException("the test agent is gone")
      stored.isPendingAgent should equal(true)
      stored.isConfirmedAgent should equal(false)
    }

    Scenario("We will update the status of an agent linked only to an account of another bank", UpdateAgentStatus, VersionOfApi) {
      val request = (v5_1_0_Request / "banks" / testBankId2.value / "agents").POST <@ (user1)
      val response = makePostRequest(request, write(postAgentJsonV510))
      response.code should equal(201)
      val otherBankLink = CustomerAccountLinkX.customerAccountLink.vend
        .getCustomerAccountLinksByCustomerId(response.body.extractAs[AgentJsonV510].agent_id)
        .openOrThrowException("could not read the test link").head
      // agent created directly, so it has no account at its own bank
      val agent = Await.result(
        AgentX.agentProvider.vend.createAgent(testBankId1.value, "legal name", "+49123456", "agent-without-account", None),
        Duration.Inf).openOrThrowException("could not create the test agent")
      CustomerAccountLinkX.customerAccountLink.vend.createCustomerAccountLink(
        agent.agentId, otherBankLink.bankId, otherBankLink.accountId, "Owner")
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, canUpdateAgentStatusAtOneBank.toString)

      When("We update the agent through its own bank")
      val requestPut = (v5_1_0_Request / "banks" / testBankId1.value / "agents" / agent.agentId).PUT <@ (user1)
      val responsePut = makePutRequest(requestPut, write(putAgentJsonV510))
      Then("We should get a 400, as for an agent without an account")
      responsePut.code should equal(400)
      responsePut.body.extractAs[ErrorMessage].message contains AgentAccountLinkNotFound shouldBe(true)
      And("The agent is unchanged")
      val stored = AgentX.agentProvider.vend.getAgentByAgentId(agent.agentId).openOrThrowException("the test agent is gone")
      stored.isPendingAgent should equal(true)
      stored.isConfirmedAgent should equal(false)
    }

    Scenario(s"We will test all endpoints successful cases", UpdateAgentStatus) {
      val bankId =randomBankId
      val request = (v5_1_0_Request / "banks" / bankId / "agents").POST <@ (user1) 
      val response = makePostRequest(request, write(postAgentJsonV510))
      response.code should equal(201)
      val agentId = response.body.extractAs[AgentJsonV510].agent_id

      {
        val request = (v5_1_0_Request / "banks" / bankId / "agents"/ agentId).GET <@ (user1)
        val response = makeGetRequest(request)
        response.code should equal(200)
        response.body.extractAs[AgentJsonV510].agent_id should equal(agentId)
        response.body.extractAs[AgentJsonV510].legal_name should equal(postAgentJsonV510.legal_name)
        response.body.extractAs[AgentJsonV510].currency should equal(postAgentJsonV510.currency)
        response.body.extractAs[AgentJsonV510].mobile_phone_number should equal(postAgentJsonV510.mobile_phone_number)
        response.body.extractAs[AgentJsonV510].is_pending_agent should equal(true)
        response.body.extractAs[AgentJsonV510].is_confirmed_agent should equal(false)
      }
      
      {
        val request = (v5_1_0_Request / "banks" / bankId / "agents").GET
        val response = makeGetRequest(request)
        response.code should equal(200)
        response.body.extractAs[MinimalAgentsJsonV510].agents.length shouldBe(0)
      }

      {
        Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canUpdateAgentStatusAtAnyBank.toString)
        val request = (v5_1_0_Request / "banks" / bankId / "agents"/ agentId).PUT <@user1
        val response = makePutRequest(request, write(putAgentJsonV510))
        response.code should equal(200)
        response.body.extractAs[AgentJsonV510].is_pending_agent should equal(putAgentJsonV510.is_pending_agent)
        response.body.extractAs[AgentJsonV510].is_confirmed_agent should equal(putAgentJsonV510.is_confirmed_agent)
      }

      //After updated the status, we can get the agents back ;
      {
        val request = (v5_1_0_Request / "banks" / bankId / "agents").GET
        val response = makeGetRequest(request)
        response.code should equal(200)
        response.body.extractAs[MinimalAgentsJsonV510].agents.length shouldBe(1)
        response.body.extractAs[MinimalAgentsJsonV510].agents.head.agent_number should equal(postAgentJsonV510.agent_number)
        response.body.extractAs[MinimalAgentsJsonV510].agents.head.legal_name should equal(postAgentJsonV510.legal_name)
      }
      
      
    }
  }
  
}