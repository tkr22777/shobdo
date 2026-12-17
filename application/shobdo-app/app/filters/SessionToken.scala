package filters

import scala.collection.JavaConverters._

/** The signed session cookie value for a session, the same value Play puts in Set-Cookie. */
object SessionToken {
  def of(session: java.util.Map[String, String]): String =
    play.api.mvc.Session.encode(session.asScala.toMap)
}
