ThisBuild / scalaVersion := "3.3.8"
ThisBuild / organization := "org.tptp"
ThisBuild / version := "0.3.0"
// Java 22 is the minimum: the formatter calls JJParser through the foreign function API (final in Java 22)
ThisBuild / scalacOptions ++= Seq("-deprecation", "-feature", "-release", "22")
ThisBuild / javacOptions ++= Seq("--release", "22")

val antlrVersion = "4.13.2"
val munit = "org.scalameta" %% "munit" % "1.3.6" % Test
val munitScalacheck = "org.scalameta" %% "munit-scalacheck" % "1.3.1" % Test

/** Resource directory of the JJParser library for the build machine, as `tptp.format.JJParser` looks it up. */
def nativePlatform: String = {
  val os = sys.props("os.name").toLowerCase match {
    case n if n.startsWith("linux")   => "linux"
    case n if n.startsWith("mac")     => "macos"
    case n if n.startsWith("windows") => "windows"
    case n                            => n.replaceAll("\\W", "")
  }
  val arch = sys.props("os.arch") match {
    case "amd64" | "x86_64"  => "x86_64"
    case "aarch64" | "arm64" => "aarch64"
    case a                   => a
  }
  s"$os-$arch"
}

def nativeLibraryName: String = sys.props("os.name").toLowerCase match {
  case n if n.startsWith("mac")     => "libtptpformat.dylib"
  case n if n.startsWith("windows") => "tptpformat.dll"
  case _                            => "libtptpformat.so"
}

lazy val root = (project in file("."))
  .aggregate(core, server)
  .settings(publish / skip := true)

lazy val core = project
  .enablePlugins(Antlr4Plugin)
  .settings(
    name := "tptp-lsp-core",
    Antlr4 / antlr4Version := antlrVersion,
    Antlr4 / antlr4PackageName := Some("tptp.syntax.generated"),
    Antlr4 / antlr4GenListener := false,
    Antlr4 / antlr4GenVisitor := false,
    libraryDependencies ++= Seq("org.antlr" % "antlr4-runtime" % antlrVersion, munit, munitScalacheck),
    // Forked tests run with core/ as working directory, so golden files resolve as src/test/resources/...
    // the hand-written language lists live next to the grammar and the BNF they come from
    Compile / unmanagedSourceDirectories += (Compile / sourceDirectory).value / "antlr4",
    Test / fork := true,
    // the server parses on a 256 MB stack (TptpLanguageServer.StackBytes); tests use the same
    Test / javaOptions ++= Seq("-Xss256m", "--enable-native-access=ALL-UNNAMED"),
    // JJParser and our entry point (native/), built with make for the build machine and shipped in the jar
    Compile / resourceGenerators += Def.task {
      val native = (ThisBuild / baseDirectory).value / "native"
      val lib = (Compile / resourceManaged).value / "tptp" / "format" / nativePlatform / nativeLibraryName
      if (!(native / "jjparser" / "Parsing.c").exists)
        sys.error("native/jjparser (JJParser) is missing: run git submodule update --init")
      val build = FileFunction.cached(streams.value.cacheDirectory / "native", FilesInfo.lastModified) { _ =>
        val exit = scala.sys.process.Process(Seq("make", "-C", native.getPath, s"OUT=${lib.getPath}")).!
        if (exit != 0) sys.error("building the JJParser library (native/) failed")
        Set(lib)
      }
      // JJParser is GPL-3.0: its license goes with the library
      val license = (Compile / resourceManaged).value / "tptp" / "format" / "JJParser-LICENSE.txt"
      IO.copyFile(native / "jjparser" / "LICENSE", license)
      build((native ** ("*.c" || "*.h" || "Makefile")).get.toSet).toSeq :+ license
    }.taskValue,
    // the full mutation run (tptp.mutation.MutationRun) runs forked with room for large axiom files
    Test / run / fork := true,
    Test / run / javaOptions ++= Seq("-Xmx5g", "-Xss256m"),
  )

lazy val server = project
  .dependsOn(core)
  .settings(
    name := "tptp-lsp-server",
    libraryDependencies ++= Seq("org.eclipse.lsp4j" % "org.eclipse.lsp4j" % "1.0.0", munit),
    assembly / mainClass := Some("tptp.server.Main"),
    // JJParser is called through the foreign function API; without this, Java warns on the first call
    assembly / packageOptions += Package.ManifestAttributes("Enable-Native-Access" -> "ALL-UNNAMED"),
    assembly / assemblyJarName := "tptp-lsp.jar",
    assembly / assemblyMergeStrategy := {
      case "module-info.class"                                      => MergeStrategy.discard
      case PathList("META-INF", "versions", _, "module-info.class") => MergeStrategy.discard
      case other =>
        val previous = (assembly / assemblyMergeStrategy).value
        previous(other)
    },
  )
