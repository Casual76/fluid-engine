/*
 * Original work Copyright 2015 Bekket McClane
 * Modified work Copyright 2016 Bartosz Schiller
 * Modified work Copyright 2023-2026 John Gray
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */

// Fluid Engine, F8.31: copiato senza cambiare le dichiarazioni native da PdfiumAndroidKt 2.0.3
// (io.legere:pdfiumandroid-core e -api, Apache-2.0). La libreria nativa libpdfiumandroid.so le registra per nome e
// firma in JNI_OnLoad: una dichiarazione cambiata o mancante e la libreria non si carica. Vedi LICENSES/PDFium.md.
package io.legere.pdfiumandroid.api

/**
 * PdfWriteCallback is the calback interface for saveAsCopy
 */
interface PdfWriteCallback {
    /**
     * WriteBlock is called by native code to write a block of data
     * @param data the data to write
     *
     * note: The name need to be exactly what it is.
     *  The native call is looking for is as WriteBlock
     *
     */
    @Suppress("FunctionNaming", "FunctionName")
    fun WriteBlock(data: ByteArray?): Int
}
