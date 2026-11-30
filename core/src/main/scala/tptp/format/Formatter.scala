package tptp.format

import org.antlr.v4.runtime.{CharStreams, Token}
import tptp.syntax.{RecordSplitter, Segment, Span, SyntaxParser}
import tptp.syntax.generated.TPTPLexer

/** Formats a TPTP document in TPTP4X's layout through the forked JJParser. */
object Formatter {

  /** The formatted text, or why the document is left as it is. Only text without syntax errors is formatted, and
    * only output our parser reads back without errors is returned. */
  def format(text: String): Either[String, String] =
    if (SyntaxParser.parse(text).allErrors.nonEmpty) Left("the document has syntax errors")
    else jjparser(text)

  /** The records `range` touches (code points), formatted: the span from the first one's start to the last one's
    * end, and its new text, without the blank line JJParser puts after a record so what follows stays as it is.
    * Only these records need to be free of syntax errors. */
  def formatRange(text: String, range: Span): Either[String, (Span, String)] = {
    val file = SyntaxParser.parse(text)
    def touched(r: Span) = if (range.length == 0) r.touches(range.start) else r.start < range.end && range.start < r.end
    val records = file.records.filter(r => touched(r.span))
    if (records.isEmpty) Left("no record in the range")
    else {
      val span = records.head.span.cover(records.last.span)
      def inside(e: Span) = span.start <= e.start && e.start < span.end
      if (records.exists(_.errors.nonEmpty) || file.errors.exists(e => inside(e.span))) Left("the range has syntax errors")
      else {
        val points = text.codePoints.toArray
        val part = new String(points, span.start, span.length)
        jjparser(part).map(out => (span, out.stripTrailing))
      }
    }
  }

  /** JJParser's layout of text without syntax errors, if our parser reads it back without errors. */
  private def jjparser(text: String): Either[String, String] =
    JJParser.format(liftComments(text)).flatMap { out =>
      if (SyntaxParser.parse(out).allErrors.nonEmpty) Left("JJParser's output does not parse") else Right(out)
    }

  /** JJParser drops comments inside a record, so each moves to a line of its own before the record, in order; a
    * single space takes its place, so the tokens around it stay apart. Offsets are code points, as ANTLR's. */
  private[format] def liftComments(text: String): String = {
    val lexer = new TPTPLexer(CharStreams.fromString(text))
    lexer.removeErrorListeners()
    val (code, comments) = Iterator.continually(lexer.nextToken()).takeWhile(_.getType != Token.EOF).toVector
      .partition(_.getChannel == Token.DEFAULT_CHANNEL)
    val records = RecordSplitter.split(code.iterator).collect { case Segment.Record(ts) =>
      (ts.head.getStartIndex, ts.last.getStopIndex + 1)
    }.toVector
    val inner = records.map((start, end) => (start, end, comments.filter(c => c.getStartIndex > start && c.getStartIndex < end)))
      .filter(_._3.nonEmpty)
    if (inner.isEmpty) text
    else {
      val points = text.codePoints.toArray
      val out = new java.lang.StringBuilder
      def copy(from: Int, until: Int): Unit = (from until until).foreach(i => out.appendCodePoint(points(i)))
      var at = 0
      for ((start, end, moved) <- inner) {
        copy(at, start)
        moved.foreach(c => out.append(c.getText).append('\n'))
        var p = start
        moved.foreach { c =>
          copy(p, c.getStartIndex)
          out.append(' ')
          p = c.getStopIndex + 1
        }
        copy(p, end)
        at = end
      }
      copy(at, points.length)
      out.toString
    }
  }
}
