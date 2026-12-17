package filters

import play.api.http.HeaderNames
import play.api.mvc.{EssentialAction, EssentialFilter, RequestHeader, Session}

/**
 * The mobile app cannot keep cookies, so it sends the signed session cookie value in
 * `X-Shobdo-Session`. A request with that header and no session cookie is treated as if it
 * carried the cookie; Play still checks the signature, so a forged value gives no session.
 */
class SessionHeaderFilter extends EssentialFilter {

  def apply(next: EssentialAction): EssentialAction = EssentialAction { rh =>
    next(SessionHeaderFilter.withSessionCookie(rh))
  }
}

object SessionHeaderFilter {

  val Header = "X-Shobdo-Session"

  private def usable(value: String): Boolean =
    value.nonEmpty && value.forall(c => c > ' ' && c < 127 && c != ';' && c != ',' && c != '"')

  def withSessionCookie(rh: RequestHeader): RequestHeader = rh.headers.get(Header) match {
    case Some(value) if usable(value) && rh.cookies.get(Session.COOKIE_NAME).isEmpty =>
      val cookie = Session.COOKIE_NAME + "=" + value
      val all = rh.headers.getAll(HeaderNames.COOKIE).filter(_.trim.nonEmpty) :+ cookie
      rh.copy(headers = rh.headers.replace(HeaderNames.COOKIE -> all.mkString("; ")))
    case _ => rh
  }
}
