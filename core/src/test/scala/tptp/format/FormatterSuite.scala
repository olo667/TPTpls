package tptp.format

import java.nio.file.{Files, Path}
import org.antlr.v4.runtime.{CharStreams, Token}
import scala.jdk.CollectionConverters.*
import scala.util.Using
import tptp.syntax.{Span, SyntaxParser}
import tptp.syntax.generated.TPTPLexer
import tptp.syntax.tree.TreePrinter

/** Formatting: TPTP4X's layout through JJParser, with comments inside a record moved before it. */
class FormatterSuite extends munit.FunSuite {

  test("a comment inside a record is moved before it") {
    assertEquals(Formatter.format("fof(a,axiom,p % why\n & q)."), Right("% why\nfof(a,axiom,\n    ( p\n    & q ) ).\n\n"))
  }

  test("moved comments keep their order, a block comment stays whole, and formatting again changes nothing") {
    val out = Formatter.format("fof(a,axiom,/* one\n two */ p & % three\n q).\nfof(b,axiom,q).")
    assertEquals(out.map(comments), Right(List("/* one\n two */", "% three")))
    // JJParser puts a blank line after a block comment
    assert(out.exists(_.startsWith("/* one\n two */\n\n% three\nfof(a,axiom,")), out)
    assertEquals(out.flatMap(Formatter.format), out)
  }

  test("a comment without whitespace around it is moved too") {
    assertEquals(Formatter.format("fof(a,axiom,~/* c */p)."), Right("/* c */\n\nfof(a,axiom,\n    ~ p ).\n\n"))
  }

  test("text with syntax errors is not formatted") {
    assert(Formatter.format("fof(a,axiom,p(,X)).").isLeft)
  }

  private val three = "fof(a,axiom,p&q).\n% mid\nfof(b,axiom,q&r).\nfof(c,axiom,r&s).\n"
  private def at(text: String, part: String): Int = text.indexOf(part)

  test("range formatting covers the records the range touches, and nothing else") {
    val inB = Span(at(three, "q&r"), at(three, "q&r") + 1)
    val b = Span(at(three, "fof(b"), at(three, "fof(c") - 1)
    assertEquals(Formatter.formatRange(three, inB), Right((b, "fof(b,axiom,\n    ( q\n    & r ) ).")))
  }

  test("a range over two records formats both and keeps the comment between them") {
    val aToB = Span(at(three, "p&q"), at(three, "q&r"))
    val out = Formatter.formatRange(three, aToB)
    assertEquals(out.map(_._1), Right(Span(0, at(three, "fof(c") - 1)))
    assertEquals(out.map(_._2.linesIterator.filter(l => l.startsWith("fof") || l.startsWith("%")).toList),
      Right(List("fof(a,axiom,", "% mid", "fof(b,axiom,")))
  }

  test("an empty range formats the record it is in") {
    assertEquals(Formatter.formatRange(three, Span.empty(at(three, "r&s"))).map(_._1), Right(Span(at(three, "fof(c"), three.length - 1)))
  }

  test("a syntax error in another record does not stop range formatting, one in the range does") {
    val broken = three.replace("r&s", "r(,s)")
    assert(Formatter.formatRange(broken, Span.empty(at(broken, "p&q"))).isRight)
    assert(Formatter.formatRange(broken, Span.empty(at(broken, "r(,s)"))).isLeft)
  }

  test("a range with no record in it is not formatted") {
    assert(Formatter.formatRange(three, Span.empty(at(three, "mid"))).isLeft)
  }

  test("range formatting an already formatted record gives the same text") {
    val text = "fof(a,axiom,\n    p ).\n"
    assertEquals(Formatter.formatRange(text, Span.empty(0)), Right((Span(0, text.length - 1), "fof(a,axiom,\n    p ).")))
  }

  private val corpus = Path.of("src/test/resources/corpus")
  private val samples = Using.resource(Files.walk(corpus))(_.iterator.asScala.filter(Files.isRegularFile(_)).toVector.sortBy(_.toString))

  test("every sample file formats to the same records and comments, and formatting again changes nothing") {
    val problems = samples.flatMap { f =>
      val text = Files.readString(f)
      val name = corpus.relativize(f)
      Formatter.format(text) match {
        case Left(why) => Some(s"$name: $why")
        case Right(out) =>
          if (shape(out) != shape(text)) Some(s"$name: records differ")
          else if (comments(out) != comments(text)) Some(s"$name: comments differ")
          else if (Formatter.format(out) != Right(out)) Some(s"$name: formatting again changes it")
          else None
      }
    }
    assert(problems.isEmpty, problems.mkString("\n"))
  }

  /** The tree without positions: equal for texts that differ only in layout. */
  private def shape(text: String): String =
    TreePrinter.print(SyntaxParser.parse(text)).replaceAll(""" outer \d+\.\.\d+""", "").replaceAll("""\d+\.\.\d+""", "")

  private def comments(text: String): List[String] = {
    val lexer = new TPTPLexer(CharStreams.fromString(text))
    Iterator.continually(lexer.nextToken()).takeWhile(_.getType != Token.EOF).filter(_.getChannel == Token.HIDDEN_CHANNEL)
      .map(_.getText.stripLineEnd).toList
  }
}
