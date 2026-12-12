package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight

/** Gli inchiostri dei recinti Markdown. Il testo senza lingua o senza una grammatica resta monocolore. */
@Immutable
data class FluidMarkdownSyntax(
  val keyword: Color,
  val string: Color,
  val comment: Color,
  val number: Color,
  val type: Color,
  val annotation: Color,
)

internal fun markdownSyntax(scheme: ColorScheme, background: Color): FluidMarkdownSyntax {
  fun ink(color: Color) = legibleFill(color, listOf(background), 4.55f)
  return FluidMarkdownSyntax(
    ink(scheme.primary), ink(scheme.tertiary), ink(scheme.onSurfaceVariant),
    ink(scheme.error), ink(scheme.secondary), ink(scheme.onPrimaryContainer),
  )
}

internal enum class CodeToken { Keyword, StringLiteral, Comment, Number, Type, Annotation }

private fun words(text: String) = text.split(' ').toSet()

/** Una scansione in avanti, senza espressioni regolari sul testo del modello. */
internal enum class CodeLanguage(val title: String, keywords: String = "") {
  Kotlin("Kotlin", "val var fun class interface object data sealed enum when if else for while do in is as by return import package try catch finally throw suspend override private public internal open abstract this super null true false"),
  Java("Java", "package import public private protected new class interface enum implements extends static final if else for while do switch case break continue this super void return try catch finally throw throws null true false"),
  Python("Python", "def class async await if elif else for in while break continue from import as return with try except finally raise yield lambda and or not is pass None True False"),
  JavaScript("JavaScript", "const let var function class extends import export default from new this if else for while in of break switch case return try catch throw async await null true false undefined"),
  TypeScript("TypeScript", "const let var function type class enum interface implements extends import export default from new this as if else for while in of break switch case return try catch throw async await null true false undefined"),
  Json("JSON", "true false null"),
  Html("HTML"), Xml("XML"), Css("CSS"),
  Shell("Shell", "if then fi else elif for do done while case esac in echo exit export function local return set"),
  Sql("SQL", "select from where as and or not null true false join left right on order group by asc desc limit insert into update set values create table drop alter delete distinct having count"),
  C("C", "const static extern struct typedef enum union if else for while do break continue switch case default return sizeof void NULL"),
  Cpp("C++", "const static extern struct typedef enum class namespace public private template typename using auto constexpr if else for while do break continue switch case default new delete return sizeof void true false nullptr"),
  Go("Go", "package import var const func type struct interface go defer if else for range break continue switch case return select chan map nil true false"),
  Rust("Rust", "fn pub use mod crate let mut const impl struct enum trait self match if else for while loop break continue in as async await move return true false"),
  Swift("Swift", "import let var func struct class enum protocol extension private public if else guard for in while switch case return try catch throws async await nil true false"),
  Yaml("YAML", "true false null yes no"), Markdown("Markdown"), Diff("Diff");

  private val reserved = words(keywords)

  companion object {
    private val byName = entries.associateBy { it.title.lowercase() } + mapOf(
      "kt" to Kotlin, "kts" to Kotlin, "py" to Python, "js" to JavaScript, "jsx" to JavaScript,
      "ts" to TypeScript, "tsx" to TypeScript, "htm" to Html, "sh" to Shell, "bash" to Shell,
      "zsh" to Shell, "cpp" to Cpp, "cc" to Cpp, "h" to C, "rs" to Rust, "yml" to Yaml,
      "md" to Markdown, "patch" to Diff,
    )
    fun of(language: String?) = byName[language?.lowercase()]
    private val types = words("int long float double char bool boolean string byte short unsigned number any unknown str i32 i64 u32 u64 usize f32 f64")
  }

  fun scan(s: String, emit: (CodeToken, Int, Int) -> Unit) {
    val markup = this == Html || this == Xml
    val hashes = this == Python || this == Shell || this == Yaml
    val slashComments = !markup && !hashes && this != Sql && this != Json && this != Markdown && this != Diff
    var i = 0
    var inTag = false
    var tagName = false
    fun untilNewline() { while (i < s.length && s[i] != '\n') i++ }
    fun untilEnd(end: String) {
      val close = s.indexOf(end, i)
      i = if (close == -1) s.length else close + end.length
    }
    while (i < s.length) {
      val start = i
      val c = s[i++]
      val next = s.getOrNull(i)
      val lineStart = start == 0 || s[start - 1] == '\n'
      val kind = when {
        c == '\n' -> continue
        this == Diff -> {
          untilNewline()
          when (c) {
            '+' -> CodeToken.StringLiteral
            '-' -> CodeToken.Number
            '@' -> CodeToken.Annotation
            else -> continue
          }
        }
        this == Markdown && lineStart && c == '#' -> { untilNewline(); CodeToken.Keyword }
        markup && s.startsWith("<!--", start) -> { i += 3; untilEnd("-->"); CodeToken.Comment }
        markup && c == '<' -> { inTag = true; tagName = true; continue }
        markup && c == '>' -> { inTag = false; continue }
        markup && !inTag -> continue
        (hashes && c == '#') || (this == Sql && c == '-' && next == '-') ||
          (slashComments && this != Css && c == '/' && next == '/') -> { untilNewline(); CodeToken.Comment }
        (slashComments || this == Sql) && c == '/' && next == '*' -> { i++; untilEnd("*/"); CodeToken.Comment }
        c == '"' || c == '\'' || c == '`' -> {
          if ((this == Kotlin || this == Python || this == Swift) && next == c && s.getOrNull(i + 1) == c) {
            i += 2
            untilEnd(c.toString().repeat(3))
          } else {
            while (i < s.length) {
              val ch = s[i++]
              if (ch == c || ch == '\n') break
              if (ch == '\\' && i < s.length) i++
            }
          }
          CodeToken.StringLiteral
        }
        c == '@' || (c == '#' && (this == C || this == Cpp || this == Rust || this == Swift)) ||
          (this == Shell && c == '$') -> {
          while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '_')) i++
          CodeToken.Annotation
        }
        c.isDigit() || (this == Css && c == '#') -> {
          while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '.' || s[i] == '_')) i++
          CodeToken.Number
        }
        c.isLetter() || c == '_' -> {
          while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '_' || ((markup || this == Css || this == Yaml) && s[i] == '-'))) i++
          val word = s.substring(start, i)
          when {
            tagName -> { tagName = false; CodeToken.Keyword }
            markup -> CodeToken.Annotation
            (this == Css || this == Yaml) && s.getOrNull(i) == ':' -> CodeToken.Type
            (if (this == Sql) word.lowercase() else word) in reserved -> CodeToken.Keyword
            word in types || c.isUpperCase() -> CodeToken.Type
            else -> continue
          }
        }
        else -> continue
      }
      emit(kind, start, i)
    }
  }
}

internal fun colorCode(body: String, lang: CodeLanguage, syntax: FluidMarkdownSyntax): AnnotatedString {
  val styles = arrayOf(
    SpanStyle(color = syntax.keyword, fontWeight = FontWeight.SemiBold),
    SpanStyle(color = syntax.string), SpanStyle(color = syntax.comment, fontStyle = FontStyle.Italic),
    SpanStyle(color = syntax.number), SpanStyle(color = syntax.type), SpanStyle(color = syntax.annotation),
  )
  return buildAnnotatedString {
    append(body)
    lang.scan(body) { token, start, end -> addStyle(styles[token.ordinal], start, end) }
  }
}
