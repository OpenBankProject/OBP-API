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

package code.webhook

import java.io.IOException

import code.webhook.WebhookActor.WebhookRequestTrait
import okhttp3._

object OkHttpWebhookClient {

  // connect only to addresses that passed the url check, and follow no redirects
  private val client = new OkHttpClient.Builder().dns(code.messageoutbox.WebhookUrlCheck.deliveryDns)
    .followRedirects(false).followSslRedirects(false).build()
  
  @throws[Exception]
  def makeAsynchronousRequest(request: Request, webhookRequest: WebhookRequestTrait): Unit = {
    client.newCall(request).enqueue(new Callback() {
      def onFailure(call: Call, e: IOException): Unit = {
        WebhookAction.webhookFailure(e.getMessage, webhookRequest)
      }

      @throws[IOException]
      def onResponse(call: Call, response: Response): Unit = {
        val responseBody = response.body
        try {
          if (!response.isSuccessful) throw new IOException("Unexpected code " + response)
          println(s"responseBody.string = ${responseBody.string}")
          WebhookAction.webhookResponse(response.code().toString, webhookRequest)
        } finally if (responseBody != null) responseBody.close()
      }
    })
  }
}
