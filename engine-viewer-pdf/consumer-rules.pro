# F8.31 · engine-viewer-pdf. libpdfiumandroid.so cerca per nome le classi del collegamento (FindClass), registra i metodi
# nativi per nome e firma (RegisterNatives in JNI_OnLoad) e richiama PdfiumNativeSourceBridge.read, PdfWriteCallback e il
# costruttore di PdfPasswordException: nomi e firme restano quelli. Sono poche classi piccole.
-keep class io.legere.pdfiumandroid.** { *; }
