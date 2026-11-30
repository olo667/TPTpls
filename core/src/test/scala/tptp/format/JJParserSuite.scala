package tptp.format

import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*

/** The forked JJParser, called in-process: TPTP4X's layout, no file system, no stdout. */
class JJParserSuite extends munit.FunSuite {

  test("a record comes back in TPTP4X's human layout") {
    assertEquals(JJParser.format("fof(c, axiom, p&q)."), Right("fof(c,axiom,\n    ( p\n    & q ) ).\n\n"))
  }

  test("comments between records are kept") {
    val out = JJParser.format("% head\nfof(a,axiom,p).\n/* block */\nfof(b,axiom,q).\n")
    assertEquals(out.map(_.linesIterator.filter(l => l.startsWith("%") || l.startsWith("/*")).toList), Right(List("% head", "/* block */")))
  }

  test("output pieces longer than JJParser's fixed 1 KB string buffer are printed whole") {
    val comment = "% " + "x" * 5000
    assertEquals(JJParser.format(s"$comment\n").map(_.trim), Right(comment))
  }

  test("an include is printed as written and never opened") {
    assertEquals(JJParser.format("include('Axioms/NOPE000-0.ax')."), Right("include('Axioms/NOPE000-0.ax').\n"))
  }

  test("nothing is written to the process's stdout, which is the LSP channel") {
    val java = Path.of(System.getProperty("java.home"), "bin", "java").toString
    val command = Vector(java, "--enable-native-access=ALL-UNNAMED", "-cp", System.getProperty("java.class.path"), "tptp.format.FormatProbe")
    val process = new ProcessBuilder(command.asJava).redirectError(ProcessBuilder.Redirect.DISCARD).start()
    val stdout = new String(process.getInputStream.readAllBytes())
    assertEquals(process.waitFor(), 0)
    assertEquals(stdout, "")
  }
}

/** Formats input that makes upstream JJParser print a warning on stdout (a symbol with two arities); prints
  * nothing itself. */
object FormatProbe {
  def main(args: Array[String]): Unit = System.err.println(JJParser.format("fof(a,axiom,p(a) & p(a,b))."))
}
