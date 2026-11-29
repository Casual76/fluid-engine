"""F8.31 · I PDF di prova di engine-viewer-pdf, scritti a mano (nessuna libreria): testo, collegamenti, indice, un modulo
compilato con la sua apparenza, annotazioni, una pagina girata, la cifratura RC4 a 128 bit (con e senza password per aprire),
un file rotto e due ostili (un indice in cerchio, una pagina enorme).

    python -I genera_pdf.py <cartella di uscita>

I file escono identici a ogni corsa (date e identificativi fissi), così le prove sul dispositivo sanno cosa aspettarsi.
"""
import hashlib
import os
import sys

# --- Il modello degli oggetti -------------------------------------------------------------------------------------------


class Name(str):
    pass


class Ref:
    def __init__(self, num):
        self.num = num


class Stream:
    def __init__(self, dictionary, data):
        self.dictionary = dictionary
        self.data = data


def rc4(key, data):
    s = list(range(256))
    j = 0
    for i in range(256):
        j = (j + s[i] + key[i % len(key)]) % 256
        s[i], s[j] = s[j], s[i]
    out = bytearray()
    i = j = 0
    for byte in data:
        i = (i + 1) % 256
        j = (j + s[i]) % 256
        s[i], s[j] = s[j], s[i]
        out.append(byte ^ s[(s[i] + s[j]) % 256])
    return bytes(out)


PAD = bytes.fromhex("28BF4E5E4E758A4164004E56FFFA01082E2E00B6D0683E802F0CA9FE6453697A")


class Security:
    """Il gestore standard di PDF 1.4, revisione 3, RC4 a 128 bit (algoritmi 2, 3 e 5 della specifica)."""

    def __init__(self, user, owner, file_id, permissions=-3904):
        self.permissions = permissions
        owner_key = hashlib.md5((owner.encode("latin-1") + PAD)[:32]).digest()
        for _ in range(50):
            owner_key = hashlib.md5(owner_key).digest()
        o = rc4(owner_key, (user.encode("latin-1") + PAD)[:32])
        for i in range(1, 20):
            o = rc4(bytes(b ^ i for b in owner_key), o)
        self.o = o
        h = hashlib.md5((user.encode("latin-1") + PAD)[:32] + o + permissions.to_bytes(4, "little", signed=True) + file_id).digest()
        for _ in range(50):
            h = hashlib.md5(h[:16]).digest()
        self.key = h[:16]
        u = rc4(self.key, hashlib.md5(PAD + file_id).digest())
        for i in range(1, 20):
            u = rc4(bytes(b ^ i for b in self.key), u)
        self.u = u + bytes(16)

    def object_key(self, num, gen=0):
        return hashlib.md5(self.key + num.to_bytes(3, "little") + gen.to_bytes(2, "little")).digest()[:16]

    def dictionary(self):
        return {Name("Filter"): Name("Standard"), Name("V"): 2, Name("R"): 3, Name("Length"): 128,
                Name("P"): self.permissions, Name("O"): HexBytes(self.o), Name("U"): HexBytes(self.u)}


class HexBytes(bytes):
    pass


def serialize(value, key):
    if isinstance(value, bool):
        return b"true" if value else b"false"
    if isinstance(value, Name):
        return b"/" + value.encode("latin-1")
    if isinstance(value, Ref):
        return b"%d 0 R" % value.num
    if isinstance(value, (int,)):
        return str(value).encode()
    if isinstance(value, float):
        return ("%.4f" % value).rstrip("0").rstrip(".").encode()
    if isinstance(value, HexBytes):
        return b"<" + bytes(value).hex().upper().encode() + b">"
    if isinstance(value, (bytes, str)):
        raw = value.encode("utf-16-be") if isinstance(value, str) and any(ord(c) > 255 for c in value) else (
            value.encode("latin-1") if isinstance(value, str) else value)
        if isinstance(value, str) and any(ord(c) > 255 for c in value):
            raw = b"\xfe\xff" + raw
        if key is not None:
            raw = rc4(key, raw)
            return b"<" + raw.hex().upper().encode() + b">"
        return b"(" + raw.replace(b"\\", b"\\\\").replace(b"(", b"\\(").replace(b")", b"\\)") + b")"
    if isinstance(value, list):
        return b"[" + b" ".join(serialize(v, key) for v in value) + b"]"
    if isinstance(value, dict):
        return b"<<" + b"".join(b"/" + k.encode("latin-1") + b" " + serialize(v, key) + b"\n" for k, v in value.items()) + b">>"
    if value is None:
        return b"null"
    raise TypeError(value)


class Pdf:
    def __init__(self, version="1.7"):
        self.version = version
        self.objects = {}
        self.count = 0

    def reserve(self):
        self.count += 1
        return Ref(self.count)

    def put(self, ref, value):
        self.objects[ref.num] = value
        return ref

    def add(self, value):
        return self.put(self.reserve(), value)

    def write(self, path, root, info, security=None, file_id=b"F8.31-prova-0001"):
        out = bytearray(b"%PDF-" + self.version.encode() + b"\n%\xe2\xe3\xcf\xd3\n")
        offsets = {}
        encrypt_ref = None
        if security is not None:
            encrypt_ref = self.add(security.dictionary())
        for num in sorted(self.objects):
            value = self.objects[num]
            key = security.object_key(num) if security is not None and num != (encrypt_ref.num if encrypt_ref else -1) else None
            offsets[num] = len(out)
            out += b"%d 0 obj\n" % num
            if isinstance(value, Stream):
                data = rc4(key, value.data) if key is not None else value.data
                d = dict(value.dictionary)
                d[Name("Length")] = len(data)
                out += serialize(d, key) + b"\nstream\n" + data + b"\nendstream"
            else:
                out += serialize(value, key)
            out += b"\nendobj\n"
        xref = len(out)
        out += b"xref\n0 %d\n0000000000 65535 f \n" % (self.count + 1)
        for num in range(1, self.count + 1):
            out += b"%010d 00000 n \n" % offsets[num]
        trailer = {Name("Size"): self.count + 1, Name("Root"): root, Name("Info"): info,
                   Name("ID"): [HexBytes(file_id), HexBytes(file_id)]}
        if encrypt_ref is not None:
            trailer[Name("Encrypt")] = encrypt_ref
        out += b"trailer\n" + serialize(trailer, None) + b"\nstartxref\n%d\n%%%%EOF\n" % xref
        with open(path, "wb") as f:
            f.write(out)


# --- I documenti ------------------------------------------------------------------------------------------------------

A4 = [0, 0, 595, 842]


def text_stream(lines):
    """Righe di testo in Helvetica: (x, y, dimensione, testo)."""
    ops = []
    for x, y, size, text in lines:
        safe = text.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
        ops.append("BT /F1 %d Tf %d %d Td (%s) Tj ET" % (size, x, y, safe))
    return "\n".join(ops).encode("latin-1")


def info(pdf, title):
    return pdf.add({Name("Title"): title, Name("Author"): "Fluid Engine", Name("Subject"): "Prove del visore PDF",
                    Name("Keywords"): "pdf, prova, visore", Name("Creator"): "genera_pdf.py",
                    Name("Producer"): "Fluid Engine F8.31", Name("CreationDate"): "D:20261129103000+01'00'",
                    Name("ModDate"): "D:20261129113000Z"})


def complete(path):
    pdf = Pdf("1.7")
    font = pdf.add({Name("Type"): Name("Font"), Name("Subtype"): Name("Type1"), Name("BaseFont"): Name("Helvetica"),
                    Name("Encoding"): Name("WinAnsiEncoding")})
    resources = {Name("Font"): {Name("F1"): font}}
    pages_ref = pdf.reserve()
    page_refs = [pdf.reserve() for _ in range(5)]
    outline_ref = pdf.reserve()
    field_ref = pdf.reserve()

    # Pagina 1: il testo, un collegamento interno a pagina 3, uno esterno, uno JavaScript (che il visore non apre).
    c1 = pdf.add(Stream({}, text_stream([
        (72, 760, 24, "Relazione di prova"),
        (72, 700, 14, "Il gatto dorme sul divano."),
        (72, 660, 14, "Vai a pagina 3"),
        (72, 620, 14, "Sito esterno"),
        (72, 580, 14, "Script da non aprire"),
    ])))
    link_internal = pdf.add({Name("Type"): Name("Annot"), Name("Subtype"): Name("Link"), Name("Rect"): [70, 655, 180, 675],
                             Name("Border"): [0, 0, 0], Name("Dest"): [page_refs[2], Name("XYZ"), 0, 842, 0]})
    link_external = pdf.add({Name("Type"): Name("Annot"), Name("Subtype"): Name("Link"), Name("Rect"): [70, 615, 170, 635],
                             Name("Border"): [0, 0, 0],
                             Name("A"): {Name("S"): Name("URI"), Name("URI"): "https://www.esempio.it/prova"}})
    link_script = pdf.add({Name("Type"): Name("Annot"), Name("Subtype"): Name("Link"), Name("Rect"): [70, 575, 230, 595],
                           Name("Border"): [0, 0, 0],
                           Name("A"): {Name("S"): Name("JavaScript"), Name("JS"): "app.alert('no')"}})
    pdf.put(page_refs[0], {Name("Type"): Name("Page"), Name("Parent"): pages_ref, Name("MediaBox"): A4,
                           Name("Resources"): resources, Name("Contents"): c1,
                           Name("Annots"): [link_internal, link_external, link_script]})

    # Pagina 2: un modulo compilato, con l'apparenza salvata (il valore si vede anche senza compilazione).
    c2 = pdf.add(Stream({}, text_stream([(72, 760, 18, "Modulo di iscrizione"), (72, 712, 12, "Nome:")])))
    appearance = pdf.add(Stream({Name("Type"): Name("XObject"), Name("Subtype"): Name("Form"), Name("BBox"): [0, 0, 200, 24],
                                 Name("Resources"): resources},
                                b"0 0 0.8 rg 0 0 200 24 re f 1 1 1 rg BT /F1 14 Tf 4 6 Td (Mario Rossi) Tj ET"))
    pdf.put(field_ref, {Name("Type"): Name("Annot"), Name("Subtype"): Name("Widget"), Name("FT"): Name("Tx"),
                        Name("T"): "nome", Name("V"): "Mario Rossi", Name("Rect"): [120, 700, 320, 724],
                        Name("F"): 4, Name("P"): page_refs[1], Name("AP"): {Name("N"): appearance}})
    pdf.put(page_refs[1], {Name("Type"): Name("Page"), Name("Parent"): pages_ref, Name("MediaBox"): A4,
                           Name("Resources"): resources, Name("Contents"): c2, Name("Annots"): [field_ref]})

    # Pagina 3: un'annotazione quadrata rossa piena, con la sua apparenza.
    c3 = pdf.add(Stream({}, text_stream([(72, 760, 18, "Capitolo tre"), (72, 720, 12, "Qui arriva il collegamento.")])))
    square_ap = pdf.add(Stream({Name("Type"): Name("XObject"), Name("Subtype"): Name("Form"), Name("BBox"): [0, 0, 100, 100]},
                               b"1 0 0 rg 0 0 100 100 re f"))
    square = pdf.add({Name("Type"): Name("Annot"), Name("Subtype"): Name("Square"), Name("Rect"): [300, 400, 400, 500],
                      Name("C"): [1, 0, 0], Name("IC"): [1, 0, 0], Name("F"): 4, Name("AP"): {Name("N"): square_ap},
                      Name("Contents"): "Una nota"})
    pdf.put(page_refs[2], {Name("Type"): Name("Page"), Name("Parent"): pages_ref, Name("MediaBox"): A4,
                           Name("Resources"): resources, Name("Contents"): c3, Name("Annots"): [square]})

    # Pagina 4: un indirizzo scritto nel testo, senza annotazione.
    c4 = pdf.add(Stream({}, text_stream([(72, 760, 14, "Scrivi a www.fluidengine.it per saperne di piu.")])))
    pdf.put(page_refs[3], {Name("Type"): Name("Page"), Name("Parent"): pages_ref, Name("MediaBox"): A4,
                           Name("Resources"): resources, Name("Contents"): c4})

    # Pagina 5: girata di 90 gradi.
    c5 = pdf.add(Stream({}, text_stream([(72, 760, 14, "Pagina girata")])))
    pdf.put(page_refs[4], {Name("Type"): Name("Page"), Name("Parent"): pages_ref, Name("MediaBox"): A4, Name("Rotate"): 90,
                           Name("Resources"): resources, Name("Contents"): c5})

    pdf.put(pages_ref, {Name("Type"): Name("Pages"), Name("Kids"): page_refs, Name("Count"): 5})

    # L'indice: Introduzione (1), Moduli (2) con Campo nome (2), Capitolo tre (3).
    intro, forms, chapter, child = (pdf.reserve() for _ in range(4))
    pdf.put(intro, {Name("Title"): "Introduzione", Name("Parent"): outline_ref, Name("Next"): forms,
                    Name("Dest"): [page_refs[0], Name("Fit")]})
    pdf.put(forms, {Name("Title"): "Moduli", Name("Parent"): outline_ref, Name("Prev"): intro, Name("Next"): chapter,
                    Name("First"): child, Name("Last"): child, Name("Count"): 1, Name("Dest"): [page_refs[1], Name("Fit")]})
    pdf.put(child, {Name("Title"): "Campo nome", Name("Parent"): forms, Name("Dest"): [page_refs[1], Name("Fit")]})
    pdf.put(chapter, {Name("Title"): "Capitolo tre", Name("Parent"): outline_ref, Name("Prev"): forms,
                      Name("Dest"): [page_refs[2], Name("Fit")]})
    pdf.put(outline_ref, {Name("Type"): Name("Outlines"), Name("First"): intro, Name("Last"): chapter, Name("Count"): 4})

    root = pdf.add({Name("Type"): Name("Catalog"), Name("Pages"): pages_ref, Name("Outlines"): outline_ref,
                    Name("AcroForm"): {Name("Fields"): [field_ref]}})
    pdf.write(path, root, info(pdf, "Relazione di prova"))


def simple(path, title, security=None, cycle=False, huge=False):
    pdf = Pdf("1.6")
    font = pdf.add({Name("Type"): Name("Font"), Name("Subtype"): Name("Type1"), Name("BaseFont"): Name("Helvetica")})
    pages_ref = pdf.reserve()
    box = [0, 0, 14400, 14400] if huge else A4
    pages = []
    for n in range(2):
        content = pdf.add(Stream({}, text_stream([(72, 760, 16, "Pagina segreta %d" % (n + 1)), (72, 720, 12, title)])))
        pages.append(pdf.add({Name("Type"): Name("Page"), Name("Parent"): pages_ref, Name("MediaBox"): box,
                              Name("Resources"): {Name("Font"): {Name("F1"): font}}, Name("Contents"): content}))
    pdf.put(pages_ref, {Name("Type"): Name("Pages"), Name("Kids"): pages, Name("Count"): 2})
    catalog = {Name("Type"): Name("Catalog"), Name("Pages"): pages_ref}
    if cycle:
        # Un indice in cerchio: la seconda voce torna alla prima, e la prima è figlia di se stessa.
        outlines = pdf.reserve()
        a, b = pdf.reserve(), pdf.reserve()
        pdf.put(a, {Name("Title"): "Uno", Name("Parent"): outlines, Name("Next"): b, Name("First"): a, Name("Last"): a,
                    Name("Dest"): [pages[0], Name("Fit")]})
        pdf.put(b, {Name("Title"): "Due", Name("Parent"): outlines, Name("Next"): a, Name("Dest"): [pages[1], Name("Fit")]})
        pdf.put(outlines, {Name("Type"): Name("Outlines"), Name("First"): a, Name("Last"): b, Name("Count"): 2})
        catalog[Name("Outlines")] = outlines
    root = pdf.add(catalog)
    pdf.write(path, root, info(pdf, title), security=security)


def main(out):
    os.makedirs(out, exist_ok=True)
    complete(os.path.join(out, "completo.pdf"))
    file_id = b"F8.31-prova-0001"
    simple(os.path.join(out, "password.pdf"), "Documento con password",
           security=Security("segreta", "proprietario", file_id))
    simple(os.path.join(out, "cifrato-aperto.pdf"), "Cifrato senza password per aprire",
           security=Security("", "proprietario", file_id))
    simple(os.path.join(out, "indice-in-cerchio.pdf"), "Indice in cerchio", cycle=True)
    simple(os.path.join(out, "pagina-enorme.pdf"), "Pagina di cinque metri", huge=True)
    with open(os.path.join(out, "rotto.pdf"), "wb") as f:
        f.write(b"%PDF-1.7\n" + bytes((i * 37 + 11) % 256 for i in range(4096)))
    with open(os.path.join(out, "completo.pdf"), "rb") as f:
        data = f.read()
    with open(os.path.join(out, "troncato.pdf"), "wb") as f:
        f.write(data[: len(data) // 2])


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else ".")
