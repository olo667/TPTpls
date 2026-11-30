package tptp.server.lsp

import java.util.concurrent.TimeUnit
import org.eclipse.{lsp4j as l}
import scala.jdk.CollectionConverters.*

class FormattingProtocolSuite extends munit.FunSuite {
  private val session = FunFixture[TestSession](_ => TestSession.start(), _.shutdown())

  private def format(s: TestSession, u: String): Vector[l.TextEdit] =
    s.server.getTextDocumentService
      .formatting(l.DocumentFormattingParams(l.TextDocumentIdentifier(u), l.FormattingOptions(4, true)))
      .get(5, TimeUnit.SECONDS).asScala.toVector

  private def formatRange(s: TestSession, u: String, range: l.Range): Vector[l.TextEdit] =
    s.server.getTextDocumentService
      .rangeFormatting(l.DocumentRangeFormattingParams(l.TextDocumentIdentifier(u), l.FormattingOptions(4, true), range))
      .get(5, TimeUnit.SECONDS).asScala.toVector

  session.test("the server offers document and range formatting") { s =>
    assertEquals(Option(s.init.getCapabilities.getDocumentFormattingProvider).map(_.getLeft), Some(java.lang.Boolean.TRUE))
    assertEquals(Option(s.init.getCapabilities.getDocumentRangeFormattingProvider).map(_.getLeft), Some(java.lang.Boolean.TRUE))
  }

  session.test("range formatting replaces only the records the range touches") { s =>
    val u = s.open("main.p", "fof(a, axiom, p&q).\nfof(b, axiom, q&r).\nfof(c, axiom, r(,s)).\n")
    val edits = formatRange(s, u, l.Range(l.Position(1, 14), l.Position(1, 15)))
    assertEquals(edits.map(_.getRange), Vector(l.Range(l.Position(1, 0), l.Position(1, 19))))
    assertEquals(edits.map(_.getNewText), Vector("fof(b,axiom,\n    ( q\n    & r ) )."))
  }

  session.test("formatting replaces the whole document with TPTP4X's layout") { s =>
    val u = s.open("main.p", "fof(a, axiom, p&q).\n% end ä\n")
    val edits = format(s, u)
    assertEquals(edits.map(_.getRange), Vector(l.Range(l.Position(0, 0), l.Position(2, 0))))
    assertEquals(edits.map(_.getNewText), Vector("fof(a,axiom,\n    ( p\n    & q ) ).\n\n% end ä\n"))
  }

  session.test("an already formatted document gets no edits") { s =>
    val u = s.open("main.p", "fof(a,axiom,\n    p ).\n\n")
    assertEquals(format(s, u), Vector.empty)
  }

  session.test("a document with syntax errors gets no edits") { s =>
    val u = s.open("main.p", "fof(a, axiom, p(,X)).\n")
    assertEquals(format(s, u), Vector.empty)
  }
}
