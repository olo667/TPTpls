package tptp.format

import java.lang.foreign.{Arena, FunctionDescriptor, Linker, MemorySegment, SymbolLookup, ValueLayout}
import java.lang.invoke.MethodHandle
import java.nio.file.{Files, StandardCopyOption}
import scala.util.Using
import scala.util.control.NonFatal

/** The forked JJParser (`native/jjparser`, GPL-3.0), called in-process through the foreign function API.
  * Its library is a resource built for one platform; on others `available` is false. */
object JJParser {

  /** TPTP4X's human layout of `text`, which must be valid TPTP: on an error JJParser prints it and ends the
    * process. Left only if the library is not available. Calls are serialized: JJParser keeps global state. */
  def format(text: String): Either[String, String] =
    native.flatMap(n =>
      synchronized {
        Using.resource(Arena.ofConfined()) { arena =>
          val out = n.format.invokeWithArguments(arena.allocateFrom(text)).asInstanceOf[MemorySegment]
          try Right(n.string(out))
          finally n.free(out)
        }
      })

  def available: Boolean = native.isRight

  /** Why the library could not be loaded, if it could not. */
  def unavailableReason: Option[String] = native.left.toOption

  private final class Native(lookup: SymbolLookup) {
    private val linker = Linker.nativeLinker()
    private def function(name: String, descriptor: FunctionDescriptor): MethodHandle =
      linker.downcallHandle(lookup.find(name).orElseThrow(), descriptor)

    val format: MethodHandle =
      function("TPTPFormat", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS))
    private val freeHandle: MethodHandle = function("TPTPFormatFree", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS))

    def free(s: MemorySegment): Unit = if (s != MemorySegment.NULL) freeHandle.invokeWithArguments(s)
    def string(s: MemorySegment): String = s.reinterpret(Long.MaxValue).getString(0)
  }

  private lazy val native: Either[String, Native] =
    try {
      val resource = s"/tptp/format/$platform/$libraryName"
      Option(getClass.getResourceAsStream(resource)) match {
        case None => Left(s"no JJParser library for $platform")
        case Some(in) =>
          // a library is loaded from a file: copy the resource out of the jar
          val file = Files.createTempFile("tptpformat", libraryName)
          file.toFile.deleteOnExit()
          Using.resource(in)(Files.copy(_, file, StandardCopyOption.REPLACE_EXISTING))
          Right(Native(SymbolLookup.libraryLookup(file, Arena.global())))
      }
    } catch { case NonFatal(e) => Left(s"loading JJParser failed: $e") }

  /** As `nativePlatform` in build.sbt. */
  private def platform: String = {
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

  private def libraryName: String = sys.props("os.name").toLowerCase match {
    case n if n.startsWith("mac")     => "libtptpformat.dylib"
    case n if n.startsWith("windows") => "tptpformat.dll"
    case _                            => "libtptpformat.so"
  }
}
