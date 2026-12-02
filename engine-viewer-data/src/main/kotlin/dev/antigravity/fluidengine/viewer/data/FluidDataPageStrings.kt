package dev.antigravity.fluidengine.viewer.data

import androidx.compose.runtime.Immutable

/** F8.52 · I nomi dei tipi della famiglia «data» ([FluidDataStrings.typeNames]), sotto il nome del file. */
@Immutable
data class FluidDataTypeStrings(
  val markdown: String = "Documento Markdown",
  val html: String = "Pagina web",
  val csv: String = "Tabella CSV",
  val tsv: String = "Tabella TSV",
  val json: String = "Dati JSON",
  val ndjson: String = "Dati NDJSON",
  val xml: String = "Documento XML",
  val plist: String = "Property list",
  val epub: String = "Libro EPUB",
  val eml: String = "Messaggio di posta",
  val ics: String = "Calendario",
  val vcf: String = "Contatti",
) {
  companion object {
    /** Le stesse parole in inglese. */
    fun english(): FluidDataTypeStrings = FluidDataTypeStrings(
      markdown = "Markdown Document",
      html = "Web Page",
      csv = "CSV Table",
      tsv = "TSV Table",
      json = "JSON Data",
      ndjson = "NDJSON Data",
      xml = "XML Document",
      plist = "Property List",
      epub = "EPUB Book",
      eml = "Email Message",
      ics = "Calendar",
      vcf = "Contacts",
    )
  }
}

/**
 * F8.52 · Le parole che le pagine dei dati scrivono, oltre a quelle di [FluidDataStrings]: l'albero (anche per
 * TalkBack), il testo sorgente, i capitoli di un libro, i nomi degli allegati di una mail e le miniature.
 */
@Immutable
data class FluidDataPageStrings(
  /** Un peso sotto i 1000 byte; [formatted] è il numero già scritto. */
  val bytes: (count: Long, formatted: String) -> String = { _, f -> "$f byte" },
  // L'albero.
  val open: String = "Apri",
  val close: String = "Chiudi",
  val copyValue: String = "Copia valore",
  val expanded: String = "aperto",
  val collapsed: String = "chiuso",
  val unreadableRest: String = "… il resto non si legge",
  /** L'avviso di un file non valido. */
  val errorAt: (line: Int, column: Int, message: String) -> String = { line, column, message ->
    "Riga $line, colonna $column: $message"
  },
  // Quanto c'è dentro un contenitore chiuso.
  val keys: (count: Int, formatted: String) -> String = { n, f -> if (n == 1) "1 chiave" else "$f chiavi" },
  val items: (count: Int, formatted: String) -> String = { n, f -> if (n == 1) "1 elemento" else "$f elementi" },
  val attributeCount: (count: Int) -> String = { if (it == 1) "1 attributo" else "$it attributi" },
  val childCount: (count: Int, formatted: String) -> String = { n, f -> if (n == 1) "1 figlio" else "$f figli" },
  val emptyContainer: String = "vuoto",
  /** Le righe di un file NDJSON, nella sua radice. */
  val rows: (count: Int, formatted: String) -> String = { n, f -> if (n == 1) "1 riga" else "$f righe" },
  // I tipi dei nodi, per TalkBack.
  val spokenObject: String = "oggetto",
  val spokenArray: String = "elenco",
  val spokenString: String = "stringa",
  val spokenNumber: String = "numero",
  val spokenBoolean: String = "vero o falso",
  val spokenNull: String = "null",
  val spokenDate: String = "data",
  val spokenData: String = "dati",
  val spokenElement: String = "elemento",
  val spokenText: String = "testo",
  val spokenAttribute: String = "attributo",
  val spokenComment: String = "commento",
  val spokenInstruction: String = "istruzione",
  /** L'avviso in coda a un testo tagliato (copiare un ramo, «Testo» di un plist binario). */
  val cutText: String = "… (testo tagliato)",
  /** Il nome dell'elemento XML che contiene l'avviso quando il primo nodo non entra. */
  val previewElement: String = "anteprima",
  /** Il testo sorgente tagliato: [size] è quanto se ne legge. */
  val truncatedSource: (size: String) -> String = { "Il file continua oltre $it: mostrato l'inizio" },
  // I libri.
  val chapterUnreadable: String = "Il capitolo non si legge",
  /** Un capitolo senza titolo; [number] da uno. */
  val chapterTitle: (number: Int) -> String = { "Capitolo $it" },
  /** La riga sotto una voce dell'indice. */
  val chapterEntry: (number: Int, percent: Int) -> String = { number, percent -> "Capitolo $number · $percent%" },
  // I nomi dei file di un allegato di una mail che non ne ha; [number] da uno.
  val attachmentName: (number: Int) -> String = { "allegato-$it" },
  val messageName: (number: Int) -> String = { "messaggio-$it.eml" },
  val inviteName: (number: Int) -> String = { "invito-$it.ics" },
  val contactName: (number: Int) -> String = { "contatto-$it.vcf" },
  /** Il nome del file di un allegato quando del suo nome non resta niente di ammesso. */
  val fallbackFileName: String = "allegato",
  // La miniatura di una mail.
  val noSender: String = "Senza mittente",
  val noSubjectThumbnail: String = "(nessun oggetto)",
  /** Nella miniatura di un Markdown, un'immagine senza testo alternativo. */
  val imagePlaceholder: String = "immagine",
) {
  companion object {
    /** Le stesse parole in inglese. */
    fun english(): FluidDataPageStrings = FluidDataPageStrings(
      bytes = { n, f -> if (n == 1L) "1 byte" else "$f bytes" },
      open = "Open",
      close = "Close",
      copyValue = "Copy value",
      expanded = "expanded",
      collapsed = "collapsed",
      unreadableRest = "… the rest can’t be read",
      errorAt = { line, column, message -> "Line $line, column $column: $message" },
      keys = { n, f -> if (n == 1) "1 key" else "$f keys" },
      items = { n, f -> if (n == 1) "1 item" else "$f items" },
      attributeCount = { if (it == 1) "1 attribute" else "$it attributes" },
      childCount = { n, f -> if (n == 1) "1 child" else "$f children" },
      emptyContainer = "empty",
      rows = { n, f -> if (n == 1) "1 line" else "$f lines" },
      spokenObject = "object",
      spokenArray = "array",
      spokenString = "string",
      spokenNumber = "number",
      spokenBoolean = "true or false",
      spokenNull = "null value",
      spokenDate = "date",
      spokenData = "data",
      spokenElement = "element",
      spokenText = "text",
      spokenAttribute = "attribute",
      spokenComment = "comment",
      spokenInstruction = "instruction",
      cutText = "… (text cut off)",
      previewElement = "preview",
      truncatedSource = { "The file goes on past $it: the beginning is shown" },
      chapterUnreadable = "The chapter can’t be read",
      chapterTitle = { "Chapter $it" },
      chapterEntry = { number, percent -> "Chapter $number · $percent%" },
      attachmentName = { "attachment-$it" },
      messageName = { "message-$it.eml" },
      inviteName = { "invite-$it.ics" },
      contactName = { "contact-$it.vcf" },
      fallbackFileName = "attachment",
      noSender = "No sender",
      noSubjectThumbnail = "(no subject)",
      imagePlaceholder = "image",
    )
  }
}

/** F8.52 · Le parole delle schede dei contatti ([FluidDataStrings.contacts]): le etichette, come in Contatti. */
@Immutable
data class FluidDataContactStrings(
  // I tipi dei telefoni, delle e-mail e degli indirizzi.
  val mobile: String = "cellulare",
  val home: String = "casa",
  val work: String = "lavoro",
  val fax: String = "fax",
  val pager: String = "cercapersone",
  val main: String = "principale",
  val otherType: String = "altro",
  val iphone: String = "iPhone",
  val car: String = "auto",
  val video: String = "video",
  /** Un campo senza tipo. */
  val phone: String = "telefono",
  val email: String = "e-mail",
  val address: String = "indirizzo",
  val website: String = "sito",
  // Gli altri campi.
  val messaging: String = "messaggi",
  val role: String = "ruolo",
  val location: String = "posizione",
  val timeZone: String = "fuso orario",
  val gender: String = "genere",
  val language: String = "lingua",
  val profile: String = "profilo",
  val birthday: String = "compleanno",
  val anniversary: String = "anniversario",
  val groups: String = "gruppi",
  val notes: String = "note",
  val photo: String = "foto",
  val remotePhoto: String = "un indirizzo web: non scaricata",
  /** La descrizione della foto per TalkBack. */
  val photoOf: (name: String) -> String = { "Foto di $it" },
  val noName: String = "Senza nome",
) {
  companion object {
    /** Le stesse parole in inglese. */
    fun english(): FluidDataContactStrings = FluidDataContactStrings(
      mobile = "mobile",
      home = "home",
      work = "work",
      fax = "fax",
      pager = "pager",
      main = "main",
      otherType = "other",
      iphone = "iPhone",
      car = "car",
      video = "video",
      phone = "phone",
      email = "email",
      address = "address",
      website = "website",
      messaging = "messaging",
      role = "role",
      location = "location",
      timeZone = "time zone",
      gender = "gender",
      language = "language",
      profile = "profile",
      birthday = "birthday",
      anniversary = "anniversary",
      groups = "groups",
      notes = "notes",
      photo = "photo",
      remotePhoto = "a web address: not downloaded",
      photoOf = { "Photo of $it" },
      noName = "No name",
    )
  }
}
