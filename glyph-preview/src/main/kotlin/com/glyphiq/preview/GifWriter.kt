package com.glyphiq.preview

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageTypeSpecifier
import javax.imageio.metadata.IIOMetadataNode

/** Minimal looping animated GIF writer using only the JDK. */
object GifWriter {

    fun write(file: File, frames: List<BufferedImage>, delayMs: Long) {
        require(frames.isNotEmpty())
        val writer = ImageIO.getImageWritersByFormatName("gif").next()
        file.parentFile?.mkdirs()
        ImageIO.createImageOutputStream(file).use { out ->
            writer.output = out
            writer.prepareWriteSequence(null)
            val type = ImageTypeSpecifier.createFromRenderedImage(frames.first())
            for (img in frames) {
                val meta = writer.getDefaultImageMetadata(type, writer.defaultWriteParam)
                val format = meta.nativeMetadataFormatName
                val root = meta.getAsTree(format) as IIOMetadataNode
                root.child("GraphicControlExtension").apply {
                    setAttribute("disposalMethod", "none")
                    setAttribute("userInputFlag", "FALSE")
                    setAttribute("transparentColorFlag", "FALSE")
                    setAttribute("delayTime", (delayMs / 10).coerceAtLeast(2).toString())
                    setAttribute("transparentColorIndex", "0")
                }
                val app = IIOMetadataNode("ApplicationExtension").apply {
                    setAttribute("applicationID", "NETSCAPE")
                    setAttribute("authenticationCode", "2.0")
                    userObject = byteArrayOf(1, 0, 0) // loop forever
                }
                root.child("ApplicationExtensions").appendChild(app)
                meta.setFromTree(format, root)
                writer.writeToSequence(IIOImage(img, null, meta), null)
            }
            writer.endWriteSequence()
        }
        writer.dispose()
    }

    private fun IIOMetadataNode.child(name: String): IIOMetadataNode {
        for (i in 0 until length) {
            val n = item(i)
            if (n.nodeName.equals(name, ignoreCase = true)) return n as IIOMetadataNode
        }
        return IIOMetadataNode(name).also { appendChild(it) }
    }
}
