package filters

import javax.inject.Inject

import play.api.Configuration
import play.api.http.HeaderNames
import play.api.mvc.{EssentialAction, EssentialFilter}
import play.filters.cors.CORSFilter

/**
 * Play's CORS filter (play.filters.cors: /api/ only), applied only to requests from the
 * mobile app origins (`shobdo.app.origins`). Every other request, the website's included,
 * passes through untouched (Play's same-origin check would fail behind the nginx proxy).
 */
class AppCorsFilter @Inject() (cors: CORSFilter, config: Configuration) extends EssentialFilter {

  private val origins: Set[String] = config.getStringSeq("shobdo.app.origins").getOrElse(Nil).toSet

  def apply(next: EssentialAction): EssentialAction = {
    val withCors = cors(next)
    EssentialAction { rh =>
      if (rh.headers.get(HeaderNames.ORIGIN).exists(origins.contains)) withCors(rh) else next(rh)
    }
  }
}
