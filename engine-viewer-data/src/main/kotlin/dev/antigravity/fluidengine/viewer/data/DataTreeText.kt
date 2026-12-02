package dev.antigravity.fluidengine.viewer.data

import dev.antigravity.fluidengine.viewer.FluidTextDecoder
import dev.antigravity.fluidengine.viewer.FluidTextDocument

/**
 * Un albero scritto come testo: JSON rientrato per oggetti ed elenchi (il «Testo» di un plist binario, che non ha un
 * testo suo, e la copia di un ramo con la pressione lunga), XML per gli elementi. Al tetto si chiude l'anteprima.
 */
internal object DataTreeText {
  private const val MaxChars = 4 * 1024 * 1024

  fun render(node: DataNode, words: DataWords = DataWords.Italian): String = Preview(words.strings.page).render(node)

  fun document(tree: DataTree, name: String, words: DataWords = DataWords.Italian): FluidTextDocument? {
    val root = tree.root ?: return null
    val bytes = render(root, words).toByteArray(Charsets.UTF_8)
    return FluidTextDecoder.decode(bytes, fileName = "$name.json", mimeType = "application/json")
  }

  private class TextLimit : RuntimeException(null, null, false, false)

  private class Preview(private val words: FluidDataPageStrings) {
    private val jsonCut = "\"${words.cutText}\""
    private val xmlCut = "<!-- ${words.cutText} -->"
    private val out = StringBuilder()
    private var limit = MaxChars
    private var truncated = false

    fun render(node: DataNode): String {
      try {
        write(node, 0, key = false)
      } catch (_: TextLimit) {
        // Il nodo di radice da solo non entra, per esempio un valore scalare o un tag con attributi enormi.
        return if (node.kind == DataKind.Element) "<${words.previewElement}>$xmlCut</${words.previewElement}>" else jsonCut
      }
      return out.toString()
    }

    private fun append(text: String) {
      if (text.length > limit - out.length) throw TextLimit()
      out.append(text)
    }

    private fun append(char: Char) {
      if (out.length >= limit) throw TextLimit()
      out.append(char)
    }

    private fun quote(text: String) {
      append('"')
      for (c in text) when (c) {
        '"' -> append("\\\"")
        '\\' -> append("\\\\")
        '\n' -> append("\\n")
        '\r' -> append("\\r")
        '\t' -> append("\\t")
        else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
      }
      append('"')
    }

    private fun xml(text: String, attribute: Boolean = false) {
      for (c in text) when (c) {
        '&' -> append("&amp;")
        '<' -> append("&lt;")
        '>' -> append("&gt;")
        '"' -> if (attribute) append("&quot;") else append(c)
        else -> append(c)
      }
    }

    private fun write(node: DataNode, depth: Int, key: Boolean) {
      val pad = "  ".repeat(depth)
      append(pad)
      if (key) {
        quote(node.name.orEmpty())
        append(": ")
      }
      when (node.kind) {
        DataKind.Object, DataKind.Array -> {
          val objectKeys = node.kind == DataKind.Object
          val close = if (objectKeys) '}' else ']'
          append(if (objectKeys) '{' else '[')
          val children = node.children.orEmpty()
          if (children.isEmpty()) append(close)
          else writeChildren(children, depth, objectKeys, ",", "\n$pad$close", if (objectKeys) "$jsonCut: true" else jsonCut)
        }
        DataKind.Element -> {
          val name = node.name.orEmpty()
          append('<')
          append(name)
          val children = node.children.orEmpty()
          // DataXml aggiunge gli attributi prima dei figli: basta scorrere il prefisso.
          var firstChild = 0
          while (firstChild < children.size) {
            val child = children[firstChild]
            if (child.kind != DataKind.Attribute) break
            append(' ')
            append(child.name.orEmpty())
            append("=\"")
            xml(child.value.orEmpty(), attribute = true)
            append('"')
            firstChild++
          }
          val value = node.value
          when {
            value != null -> {
              append('>')
              xml(value)
              append("</$name>")
            }
            firstChild == children.size -> append("/>")
            else -> {
              append('>')
              writeChildren(children.subList(firstChild, children.size), depth, false, "", "\n$pad</$name>", xmlCut)
            }
          }
        }
        DataKind.String, DataKind.Date, DataKind.Data -> quote(node.value.orEmpty())
        DataKind.Text -> xml(node.value.orEmpty())
        DataKind.Comment -> {
          append("<!-- ")
          append(node.value.orEmpty())
          append(" -->")
        }
        DataKind.Instruction -> {
          append("<?")
          append(node.value.orEmpty())
          append("?>")
        }
        DataKind.Attribute -> {
          append(node.name.orEmpty())
          append("=\"")
          xml(node.value.orEmpty(), attribute = true)
          append('"')
        }
        else -> append(node.value.orEmpty())
      }
    }

    private fun writeChildren(
      children: List<DataNode>,
      depth: Int,
      objectKeys: Boolean,
      separator: String,
      closing: String,
      marker: String,
    ) {
      val parentLimit = limit
      limit -= closing.length
      val cutLine = "\n" + "  ".repeat(depth + 1) + marker
      var checkpoint = -1
      var checkpointNeedsSeparator = false
      try {
        for ((index, child) in children.withIndex()) {
          val more = index > 0
          val prefix = if (more) separator else ""
          if (prefix.length + cutLine.length <= limit - out.length) {
            checkpoint = out.length
            checkpointNeedsSeparator = more
          }
          append(prefix)
          append('\n')
          write(child, depth + 1, key = objectKeys)
          if (truncated) break
        }
      } catch (error: TextLimit) {
        // Torna all'ultimo confine fra figli dove l'avviso entra. Gli antenati hanno già riservato le loro chiusure.
        if (checkpoint < 0) throw error
        out.setLength(checkpoint)
        if (checkpointNeedsSeparator) append(separator)
        append(cutLine)
        truncated = true
      } finally {
        limit = parentLimit
      }
      append(closing)
    }
  }
}
