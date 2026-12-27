package com.codex.remote.ui.screens

import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.CharacterStyle
import android.util.TypedValue
import android.widget.TextView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import io.noties.markwon.Markwon
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.node.Document
import org.commonmark.node.Node
import org.commonmark.node.Paragraph

private data class Cell(val value: Spanned, val align: TextAlign) {
    val plain = value.getSpans(0,value.length,CharacterStyle::class.java).isEmpty()
    val status = plain && value.startsWith("✅") && value.length in 2..10
}
private sealed interface Part {
    data class Prose(val text: Spanned): Part
    data class Table(val rows: List<List<Cell>>): Part
}

private fun Node.children() = generateSequence(firstChild) { it.next }.toList()

// Split only top-level GFM tables. Keep the parsed inline nodes, including links,
// emphasis and code. Escaped pipes and fenced code are handled by the parser.
private fun Markwon.parts(source: String): List<Part> {
    val doc = parse(source)
    val nodes = doc.children()
    if (nodes.none { it is TableBlock }) return listOf(Part.Prose(render(doc)))
    val parts = mutableListOf<Part>()
    var prose = Document()
    fun flush() {
        if (prose.firstChild != null) parts.add(Part.Prose(render(prose)))
        prose = Document()
    }
    for (node in nodes) {
        if (node !is TableBlock) {
            prose.appendChild(node)
            continue
        }
        flush()
        val rows = node.children().flatMap { it.children() }.map { row ->
            row.children().filterIsInstance<TableCell>().map { cell ->
                val line = Paragraph()
                cell.children().forEach { line.appendChild(it) }
                val content = Document().apply { appendChild(line) }
                Cell(render(content),when(cell.alignment) {
                    TableCell.Alignment.RIGHT -> TextAlign.End
                    TableCell.Alignment.CENTER -> TextAlign.Center
                    else -> TextAlign.Start
                })
            }
        }
        if (rows.any { it.isNotEmpty() }) parts.add(Part.Table(rows))
    }
    flush()
    return parts
}

@Composable
internal fun RichMarkdown(markwon: Markwon, text: String, modifier: Modifier) {
    val parts = remember(markwon,text) { markwon.parts(text) }
    Column(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        parts.forEach {
            when(it) {
                is Part.Prose -> RichText(markwon,it.text,15.sp)
                is Part.Table -> TableView(markwon,it.rows)
            }
        }
    }
}

@Composable
private fun RichText(markwon: Markwon, value: Spanned, size: TextUnit) {
    val ink = MaterialTheme.colorScheme.onSurface.toArgb()
    val pixels = with(LocalDensity.current) { size.toPx() }
    AndroidView(factory={ context ->
        TextView(context).apply {
            setTextIsSelectable(true)
            movementMethod = LinkMovementMethod.getInstance()
            includeFontPadding = false
            setLineSpacing(0f,1.22f)
        }
    },update={ view ->
        view.setTextColor(ink)
        view.setLinkTextColor(ChatBlue.toArgb())
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX,pixels)
        if(view.tag !== value) {
            markwon.setParsedMarkdown(view,value)
            view.tag = value
        }
    },modifier=Modifier.fillMaxWidth())
}

@Composable
private fun TableView(markwon: Markwon, rows: List<List<Cell>>) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    Surface(shape=RoundedCornerShape(14.dp),color=colors.background,
        border=BorderStroke(1.dp,colors.outlineVariant)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val widths = remember(rows,maxWidth,density) {
                with(density) {
                    val paint = TextPaint().apply { textSize=14.sp.toPx() }
                    val sizes = List(rows.maxOf { it.size }) { i ->
                        val natural = rows.maxOf { row ->
                            val cell = row.getOrNull(i)
                            if (cell==null) 0f else paint.measureText(cell.value.toString()) + if(cell.status) 8.dp.toPx() else 0f
                        }.toDp() + 24.dp
                        natural.coerceIn(70.dp,230.dp)
                    }
                    val sum = sizes.fold(0.dp) { a,b -> a+b }
                    val largest = sizes.indices.maxBy { sizes[it] }
                    sizes.mapIndexed { i, width ->
                        when {
                            sum < maxWidth -> width + (maxWidth-sum)/sizes.size
                            sizes.size==2 && i==largest -> maxOf(maxWidth/2,maxWidth-sizes[1-i])
                            sizes.size==2 -> minOf(maxWidth/2,width)
                            else -> width
                        }
                    }
                }
            }
            SelectionContainer {
                Column(Modifier.horizontalScroll(rememberScrollState()).width(widths.fold(0.dp) { a,b -> a+b })) {
                    rows.forEachIndexed { index,cells ->
                        if (index>0) HorizontalDivider(thickness=.6.dp,color=colors.outlineVariant)
                        Row(Modifier.fillMaxWidth().background(if(index==0) colors.surfaceVariant else Color.Transparent),
                            verticalAlignment=Alignment.CenterVertically) {
                            cells.forEachIndexed { i,cell ->
                                Row(Modifier.width(widths[i]).padding(horizontal=10.dp,vertical=9.dp),
                                    verticalAlignment=Alignment.CenterVertically) {
                                    when {
                                        !cell.plain -> RichText(markwon,cell.value,14.sp)
                                        cell.status -> {
                                            Icon(Icons.Outlined.CheckCircle,"完成",Modifier.size(15.dp),tint=colors.secondary)
                                            Spacer(Modifier.width(4.dp))
                                            Text(cell.value.toString().drop(1).trim(),color=colors.secondary,fontSize=13.sp,lineHeight=19.sp)
                                        }
                                        else -> Text(cell.value.toString(),Modifier.fillMaxWidth(),textAlign=cell.align,
                                            fontSize=if(index==0) 13.sp else 14.sp,lineHeight=20.sp,
                                            color=if(index==0) colors.onSurfaceVariant else colors.onSurface,
                                            fontWeight=if(index==0) FontWeight.Medium else FontWeight.Normal)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
