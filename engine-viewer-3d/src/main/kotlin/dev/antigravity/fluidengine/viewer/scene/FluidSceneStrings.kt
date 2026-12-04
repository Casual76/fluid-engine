package dev.antigravity.fluidengine.viewer.scene

import androidx.compose.runtime.Immutable
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords

/**
 * F8.52 · Le parole della famiglia dei modelli 3D: il pannello info, i comandi della barra e di «•••», la pagina del
 * modello e le frasi degli errori (anche di [openFluidSceneModel] e di [FluidSceneModel.load]). Di serie (F8.53) nella lingua del telefono, italiano o inglese.
 * La famiglia si trova da sola (`META-INF/services`): un'app con parole sue le cambia una volta all'avvio:
 *
 * ```kotlin
 * FluidSceneStrings.current = FluidSceneStrings.english()
 * ```
 *
 * I nomi dei formati (GLB, glTF, OBJ, STL) e i nomi delle animazioni scritti nel file non si traducono.
 */
@Immutable
data class FluidSceneStrings(
  // Il pannello info.
  val format: String = "Formato",
  val triangles: String = "Triangoli",
  val vertices: String = "Vertici",
  val materials: String = "Materiali",
  val textures: String = "Texture",
  val animations: String = "Animazioni",
  val dimensions: String = "Dimensioni",
  val sectionModel: String = "Modello",
  // La barra, «•••» e la pagina.
  val pause: String = "Pausa",
  val play: String = "Riproduci",
  /** Il nome di un'animazione che il file non nomina; [number] da uno. */
  val animation: (number: Int) -> String = { "Animazione $it" },
  val frame: String = "Inquadra",
  val autoRotate: String = "Rotazione automatica",
  val cannotOpen: String = "Il modello non si apre su questo dispositivo",
  val openWith: String = "Apri con…",
  val description: (name: String) -> String = { "Modello 3D, $it" },
  /** Il nome di «•••». */
  val more: String = "Altro",
  /** Le frasi degli errori: in `FluidViewerException.message`. */
  val errors: FluidSceneErrorStrings = FluidSceneErrorStrings(),
) {
  companion object {
    /**
     * Le parole in uso. Di serie (F8.53) quelle della lingua del processo ([FluidLanguage.current]): `FluidSceneStrings()` su un
     * telefono italiano, [english] su tutti gli altri, e seguono un cambio di lingua. Un'app che le cambia all'avvio vince.
     */
    @JvmStatic
    var current: FluidSceneStrings
      get() = explicit ?: of(FluidLanguage.current)
      set(value) { explicit = value }

    @Volatile
    private var explicit: FluidSceneStrings? = null

    private val ByLanguage = FluidLanguageWords({ FluidSceneStrings() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidSceneStrings()` in italiano, [english] in inglese. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidSceneStrings = ByLanguage.of(language)

    /**
     * Le stesse parole in inglese. Dalla F8.53 la riga all'avvio `FluidSceneStrings.current = FluidSceneStrings.english()` non serve
     * più (su un telefono che non è in italiano sono già queste); resta valida.
     */
    fun english(): FluidSceneStrings = FluidSceneStrings(
      format = "Format",
      triangles = "Triangles",
      vertices = "Vertices",
      materials = "Materials",
      textures = "Textures",
      animations = "Animations",
      dimensions = "Dimensions",
      sectionModel = "Model",
      pause = "Pause",
      play = "Play",
      animation = { "Animation $it" },
      frame = "Frame",
      autoRotate = "Auto-Rotate",
      cannotOpen = "This device can’t open the model",
      openWith = "Open with…",
      description = { "3D model, $it" },
      more = "More",
      errors = FluidSceneErrorStrings.english(),
    )
  }
}

/** F8.52 · Le frasi degli errori della famiglia dei modelli 3D ([FluidSceneStrings.errors]). */
@Immutable
data class FluidSceneErrorStrings(
  val filamentCannotRead: String = "Filament non legge il modello",
  val missingResource: String = "Manca una risorsa del modello",
  val filamentCannotLoad: String = "Filament non riesce a caricare le risorse",
  val unsupportedFormat: String = "Formato 3D non supportato",
  val missingFile: (path: String) -> String = { "Manca il file $it nella cartella del modello" },
  val incompleteFile: (path: String) -> String = { "Il file $it è incompleto" },
  val gltfTooLarge: String = "Il documento glTF supera il limite di lettura",
  val badGlbHeader: String = "Intestazione GLB non valida",
  val badGlbIndex: String = "Indice GLB non valido",
  val glbIndexTooLarge: String = "L'indice GLB supera il limite di lettura",
  val incompleteGlbSection: String = "Sezione GLB incompleta",
  val notJson: String = "Il documento glTF non contiene un oggetto JSON valido",
  val needsGltf2: String = "Serve un modello glTF 2.0",
  val tooManyElements: String = "Il modello contiene troppi elementi",
  val unsupportedExtension: (name: String) -> String = { "Estensione glTF richiesta non supportata: $it" },
  val resourceTooLarge: String = "Una risorsa del modello supera il limite di lettura",
  val tooManyResources: String = "Il modello ha troppe risorse esterne",
  val missingScene: String = "La scena glTF non esiste",
  val noGeometry: String = "La scena non contiene geometria",
  val gltfIndexTooLarge: String = "L'indice glTF supera il limite di lettura",
  val glbTooLarge: String = "Il modello GLB supera il limite di lettura",
  val tooManyLevels: String = "La scena contiene troppi livelli",
  val circularNodes: String = "Indice dei nodi glTF ripetuto o circolare",
  val nodeOutOfRange: String = "Nodo glTF fuori indice",
  val meshOutOfRange: String = "Mesh glTF fuori indice",
  val tooManyParts: String = "La scena contiene troppe parti",
  val noPositions: String = "Geometria glTF senza posizioni",
  val tooManyVertices: String = "La geometria supera il limite di vertici o indici",
  val unsupportedPrimitive: String = "Primitiva glTF non supportata",
  val sceneTooLarge: String = "La scena supera un milione di triangoli o tre milioni di vertici",
  val badMeasures: String = "Le misure del modello non sono valide",
  /** [max]: il tetto dei triangoli di un STL o di un OBJ convertito. */
  val convertedTooLarge: (max: Int) -> String = { "STL e OBJ supportano fino a $it triangoli" },
  val stlTooLarge: (max: Int) -> String = { "STL supporta fino a $it triangoli" },
  val tooManyMaterials: String = "Il modello usa troppi materiali",
  val incompleteStlFace: String = "Faccia STL incompleta",
  val tooManyStlVertices: String = "Troppi vertici in una faccia STL",
  val objIndexTooLarge: String = "L'indice OBJ supera un milione di voci per attributo",
  /** Dalla F8.96 (E-68) non si usa più: un MTL che manca lascia il modello grigio. Resta per le app che la scrivono. */
  val missingMaterial: (path: String) -> String = { "Manca il materiale OBJ $it" },
  val unsupportedObjFace: String = "La faccia OBJ ha un numero di vertici non supportato",
  /** Dalla F8.96 (E-68) non si usa più: una texture che manca lascia il colore del materiale. Resta per le app. */
  val missingTexture: (path: String) -> String = { "Manca la texture OBJ $it" },
  val badObjIndex: String = "Indice OBJ non valido",
  val objIndexOutOfRange: String = "Indice OBJ fuori dalla tabella",
  val degenerateObjFace: String = "La faccia OBJ è degenere o si interseca",
  val objLibraryTooLarge: String = "La libreria OBJ usa troppi materiali",
  val incompleteMtlColor: String = "Colore MTL incompleto",
  val unsupportedMtlOption: String = "Opzione della texture MTL non supportata",
  val unsupportedMtlTexture: String = "La texture MTL deve essere PNG o JPEG",
  val badCoordinates: String = "Il modello contiene coordinate non valide",
  val incompleteCoordinate: String = "Coordinata incompleta",
  val noTriangles: String = "Il modello non contiene triangoli",
  val convertedModelTooLarge: String = "Il modello convertito è troppo grande",
  val modelTooLarge: String = "Il modello e le sue risorse superano il limite di lettura",
  val badResourcePath: String = "Percorso della risorsa non valido",
  val resourceOutsideFolder: String = "Il modello richiede una risorsa fuori dalla cartella",
  val unsupportedTexture: String = "Una texture del modello non è PNG, JPEG, KTX2 o WebP",
  val textureSideTooLarge: (max: Int) -> String = { "Una texture del modello supera $it pixel per lato" },
  val badTextureSize: String = "Una texture del modello non ha misure valide",
  val textureMemory: String = "Le texture del modello superano il limite di memoria",
) {
  companion object {
    fun english(): FluidSceneErrorStrings = FluidSceneErrorStrings(
      filamentCannotRead = "Filament can’t read the model",
      missingResource = "A model resource is missing",
      filamentCannotLoad = "Filament can’t load the resources",
      unsupportedFormat = "Unsupported 3D format",
      missingFile = { "The file $it is missing from the model folder" },
      incompleteFile = { "The file $it is incomplete" },
      gltfTooLarge = "The glTF document is over the read limit",
      badGlbHeader = "Invalid GLB header",
      badGlbIndex = "Invalid GLB index",
      glbIndexTooLarge = "The GLB index is over the read limit",
      incompleteGlbSection = "Incomplete GLB chunk",
      notJson = "The glTF document has no valid JSON object",
      needsGltf2 = "A glTF 2.0 model is required",
      tooManyElements = "The model has too many elements",
      unsupportedExtension = { "Required glTF extension not supported: $it" },
      resourceTooLarge = "A model resource is over the read limit",
      tooManyResources = "The model has too many external resources",
      missingScene = "The glTF scene doesn’t exist",
      noGeometry = "The scene has no geometry",
      gltfIndexTooLarge = "The glTF index is over the read limit",
      glbTooLarge = "The GLB model is over the read limit",
      tooManyLevels = "The scene has too many levels",
      circularNodes = "Repeated or circular glTF node index",
      nodeOutOfRange = "glTF node out of range",
      meshOutOfRange = "glTF mesh out of range",
      tooManyParts = "The scene has too many parts",
      noPositions = "glTF geometry without positions",
      tooManyVertices = "The geometry is over the vertex or index limit",
      unsupportedPrimitive = "Unsupported glTF primitive",
      sceneTooLarge = "The scene is over one million triangles or three million vertices",
      badMeasures = "The model measurements aren’t valid",
      convertedTooLarge = { "STL and OBJ support up to $it triangles" },
      stlTooLarge = { "STL supports up to $it triangles" },
      tooManyMaterials = "The model uses too many materials",
      incompleteStlFace = "Incomplete STL facet",
      tooManyStlVertices = "Too many vertices in an STL facet",
      objIndexTooLarge = "The OBJ index is over one million entries per attribute",
      missingMaterial = { "Missing OBJ material $it" },
      unsupportedObjFace = "The OBJ face has an unsupported number of vertices",
      missingTexture = { "Missing OBJ texture $it" },
      badObjIndex = "Invalid OBJ index",
      objIndexOutOfRange = "OBJ index out of range",
      degenerateObjFace = "The OBJ face is degenerate or self-intersecting",
      objLibraryTooLarge = "The OBJ library uses too many materials",
      incompleteMtlColor = "Incomplete MTL color",
      unsupportedMtlOption = "Unsupported MTL texture option",
      unsupportedMtlTexture = "The MTL texture must be PNG or JPEG",
      badCoordinates = "The model has invalid coordinates",
      incompleteCoordinate = "Incomplete coordinate",
      noTriangles = "The model has no triangles",
      convertedModelTooLarge = "The converted model is too large",
      modelTooLarge = "The model and its resources are over the read limit",
      badResourcePath = "Invalid resource path",
      resourceOutsideFolder = "The model asks for a resource outside its folder",
      unsupportedTexture = "A model texture isn’t PNG, JPEG, KTX2 or WebP",
      textureSideTooLarge = { "A model texture is over $it pixels per side" },
      badTextureSize = "A model texture has invalid dimensions",
      textureMemory = "The model textures are over the memory limit",
    )
  }
}
