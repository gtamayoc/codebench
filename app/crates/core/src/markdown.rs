//! El Markdown de las notas convertido a HTML, igual que `notes/Markdown.java`. Todo el texto del usuario se
//! escapa: las únicas etiquetas son las que se generan aquí, y los enlaces solo pueden ser `http` o `https`.

use std::fmt::Write as _;

use crate::json::is_java_whitespace;

const MAX_QUOTE_DEPTH: usize = 16;

/// Línea del texto original; `number` es su índice desde 0, también dentro de las citas.
struct Line<'a> {
    text: &'a str,
    number: usize,
}

/// `\s` de las expresiones regulares de Java.
fn is_space(c: char) -> bool {
    matches!(c, ' ' | '\t' | '\n' | '\u{B}' | '\u{C}' | '\r')
}

/// `Character.isWhitespace`.
fn is_white(c: char) -> bool {
    u16::try_from(c as u32).is_ok_and(is_java_whitespace)
}

/// Lo que `.` no admite.
fn one_line(text: &str) -> bool {
    !text.contains(['\n', '\r', '\u{85}', '\u{2028}', '\u{2029}'])
}

fn is_blank(text: &str) -> bool {
    text.chars().all(is_white)
}

/// `^\s*(#{1,6})(?:\s+(.*))?$` → nivel y título.
fn heading(text: &str) -> Option<(usize, &str)> {
    let rest = text.trim_start_matches(is_space);
    let level = rest.len() - rest.trim_start_matches('#').len();
    let after = &rest[level..];
    if level == 0 || level > 6 {
        return None;
    }
    let title = after.trim_start_matches(is_space);
    (after.is_empty() || (title.len() < after.len() && one_line(title))).then_some((level, title))
}

/// `^\s*-{3,}\s*$`
fn is_rule(text: &str) -> bool {
    let middle = text.trim_matches(is_space);
    middle.len() >= 3 && middle.bytes().all(|b| b == b'-')
}

/// `^\s*```.*$`
fn is_fence(text: &str) -> bool {
    text.trim_start_matches(is_space)
        .strip_prefix("```")
        .is_some_and(one_line)
}

/// `^\s*```\s*$`
fn is_fence_end(text: &str) -> bool {
    text.trim_matches(is_space) == "```"
}

/// `^\s*>\s?(.*)$` → lo citado.
fn quoted(text: &str) -> Option<&str> {
    let rest = text.trim_start_matches(is_space).strip_prefix('>')?;
    let rest = rest.strip_prefix(is_space).unwrap_or(rest);
    one_line(rest).then_some(rest)
}

struct Item<'a> {
    indent: &'a str,
    ordered: bool,
    content: &'a str,
}

/// `^(\s*)([-*]|\d+\.)\s+(.*)$`
fn item(text: &str) -> Option<Item<'_>> {
    let rest = text.trim_start_matches(is_space);
    let indent = &text[..text.len() - rest.len()];
    let (ordered, after) = if let Some(after) = rest.strip_prefix(['-', '*']) {
        (false, after)
    } else {
        let digits = rest.len() - rest.trim_start_matches(|c: char| c.is_ascii_digit()).len();
        if digits == 0 {
            return None;
        }
        (true, rest[digits..].strip_prefix('.')?)
    };
    let content = after.trim_start_matches(is_space);
    (content.len() < after.len() && one_line(content)).then_some(Item {
        indent,
        ordered,
        content,
    })
}

/// `^\[([ xX])\](?:\s+(.*))?$` → marcada y resto.
fn task(content: &str) -> Option<(bool, &str)> {
    let rest = content.strip_prefix('[')?;
    let checked = match rest.chars().next()? {
        ' ' => false,
        'x' | 'X' => true,
        _ => return None,
    };
    let after = rest[1..].strip_prefix(']')?;
    let label = after.trim_start_matches(is_space);
    (after.is_empty() || (label.len() < after.len() && one_line(label))).then_some((checked, label))
}

/// Convierte `source` en HTML. El Markdown incompleto se muestra como texto.
pub fn to_html(source: &str) -> String {
    let text = source.replace('\r', "");
    let lines: Vec<Line> = text
        .split('\n')
        .enumerate()
        .map(|(number, text)| Line { text, number })
        .collect();
    let mut out = String::new();
    blocks(&lines, 0, &mut out);
    out
}

/// Posición, en unidades UTF-16 (las del editor), de la letra entre corchetes de la casilla de la línea `line`.
pub fn task_box_offset(source: &str, line: usize) -> Option<usize> {
    let mut start = 0;
    for _ in 0..line {
        start += source[start..].find('\n')? + 1;
    }
    let end = source[start..]
        .find('\n')
        .map_or(source.len(), |n| start + n);
    // Como `to_html`, ignora los retornos de carro: `at[k]` es la posición real del byte `k` sin ellos.
    let mut plain = String::new();
    let mut at = Vec::new();
    for (offset, c) in source[start..end].char_indices() {
        if c != '\r' {
            plain.push(c);
            at.extend((0..c.len_utf8()).map(|i| start + offset + i));
        }
    }
    let mut text = plain.as_str();
    while let Some(inner) = quoted(text) {
        text = inner;
    }
    let found = item(text)?;
    task(found.content)?;
    // El contenido es un sufijo de la línea: la letra va justo después del corchete.
    let letter = plain.len() - found.content.len() + 1;
    Some(source[..at[letter]].encode_utf16().count())
}

fn blocks(lines: &[Line], depth: usize, out: &mut String) {
    let mut i = 0;
    while i < lines.len() {
        let text = lines[i].text;
        if is_blank(text) {
            i += 1;
        } else if is_fence(text) {
            i = code_block(lines, i, out);
        } else if let Some((level, title)) = heading(text) {
            // Escribir en un String no falla.
            let _ = write!(out, "<h{level}>");
            inline(title.trim_matches(|c: char| c <= ' '), out);
            let _ = writeln!(out, "</h{level}>");
            i += 1;
        } else if is_rule(text) {
            out.push_str("<hr>\n");
            i += 1;
        } else if quoted(text).is_some() {
            i = quote(lines, i, out, depth);
        } else if item(text).is_some() {
            i = list(lines, i, out);
        } else if is_table_start(lines, i) {
            i = table(lines, i, out);
        } else {
            i = paragraph(lines, i, out);
        }
    }
}

fn code_block(lines: &[Line], start: usize, out: &mut String) -> usize {
    let code: Vec<&str> = lines[start + 1..]
        .iter()
        .map(|line| line.text)
        .take_while(|text| !is_fence_end(text))
        .collect();
    out.push_str("<pre><code>");
    escape_into(out, &code.join("\n"));
    out.push_str("</code></pre>\n");
    // Salta la línea de cierre; sin cierre, el bloque llega hasta el final.
    start + 1 + code.len() + 1
}

fn quote(lines: &[Line], start: usize, out: &mut String, depth: usize) -> usize {
    // Demasiado anidada: se muestra como texto.
    if depth >= MAX_QUOTE_DEPTH {
        return paragraph(lines, start, out);
    }
    let inner: Vec<Line> = lines[start..]
        .iter()
        .map_while(|line| {
            quoted(line.text).map(|text| Line {
                text,
                number: line.number,
            })
        })
        .collect();
    out.push_str("<blockquote>\n");
    blocks(&inner, depth + 1, out);
    out.push_str("</blockquote>\n");
    start + inner.len()
}

fn list(lines: &[Line], start: usize, out: &mut String) -> usize {
    let mut open: Vec<(usize, &str)> = Vec::new();
    let close = |out: &mut String, tag: &str| {
        let _ = writeln!(out, "</li></{tag}>");
    };
    let mut j = start;
    while j < lines.len() {
        let text = lines[j].text;
        if is_blank(text) {
            // Una línea en blanco solo continúa la lista si el texto siguiente es otro elemento.
            let next = (j + 1..lines.len()).find(|&n| !is_blank(lines[n].text));
            match next {
                Some(next) if item(lines[next].text).is_some() => {
                    j = next;
                    continue;
                }
                _ => break,
            }
        }
        let Some(found) = item(text) else {
            break;
        };
        let tag = if found.ordered { "ol" } else { "ul" };
        let indent: usize = found
            .indent
            .chars()
            .map(|c| if c == '\t' { 4 } else { 1 })
            .sum();
        while let Some(&(level, open_tag)) = open.last() {
            if level <= indent {
                break;
            }
            open.pop();
            close(out, open_tag);
        }
        if let Some(&(level, open_tag)) = open.last()
            && level == indent
        {
            if open_tag == tag {
                out.push_str("</li>\n");
            } else {
                open.pop();
                close(out, open_tag);
            }
        }
        if open.last().is_none_or(|&(level, _)| level < indent) {
            let _ = writeln!(out, "<{tag}>");
            open.push((indent, tag));
        }
        out.push_str("<li>");
        list_item(found.content, lines[j].number, out);
        out.push('\n');
        j += 1;
    }
    while let Some((_, tag)) = open.pop() {
        close(out, tag);
    }
    j
}

fn list_item(content: &str, number: usize, out: &mut String) {
    let Some((checked, rest)) = task(content) else {
        inline(content, out);
        return;
    };
    let mark = if checked { "[x]" } else { "[ ]" };
    let _ = write!(out, "<a href=\"task:{number}\">{mark}</a>");
    if !rest.is_empty() {
        out.push(' ');
        inline(rest, out);
    }
}

fn cells(row: &str) -> Vec<&str> {
    let trim = |s: &str| -> usize { s.len() - s.trim_start_matches(|c: char| c <= ' ').len() };
    let mut s = &row[trim(row)..];
    s = s.trim_end_matches(|c: char| c <= ' ');
    s = s.strip_prefix('|').unwrap_or(s);
    s = s.strip_suffix('|').unwrap_or(s);
    s.split('|')
        .map(|cell| cell.trim_matches(|c: char| c <= ' '))
        .collect()
}

/// `:?-+:?`
fn is_cell_rule(cell: &str) -> bool {
    let cell = cell.strip_prefix(':').unwrap_or(cell);
    let cell = cell.strip_suffix(':').unwrap_or(cell);
    !cell.is_empty() && cell.bytes().all(|b| b == b'-')
}

fn is_table_start(lines: &[Line], i: usize) -> bool {
    let Some(next) = lines.get(i + 1) else {
        return false;
    };
    let (header, delimiter) = (lines[i].text, next.text);
    if !header.contains('|') || !delimiter.contains('|') {
        return false;
    }
    let rules = cells(delimiter);
    rules.len() == cells(header).len() && rules.iter().all(|rule| is_cell_rule(rule))
}

fn table(lines: &[Line], start: usize, out: &mut String) -> usize {
    let head = cells(lines[start].text);
    out.push_str("<table><tr>");
    for cell in &head {
        out.push_str("<th>");
        inline(cell, out);
        out.push_str("</th>");
    }
    out.push_str("</tr>");
    let mut j = start + 2;
    while j < lines.len() && !is_blank(lines[j].text) && lines[j].text.contains('|') {
        let row = cells(lines[j].text);
        out.push_str("<tr>");
        for k in 0..head.len() {
            out.push_str("<td>");
            inline(row.get(k).copied().unwrap_or(""), out);
            out.push_str("</td>");
        }
        out.push_str("</tr>");
        j += 1;
    }
    out.push_str("</table>\n");
    j
}

fn starts_block(lines: &[Line], j: usize) -> bool {
    let text = lines[j].text;
    is_blank(text)
        || is_fence(text)
        || heading(text).is_some()
        || is_rule(text)
        || quoted(text).is_some()
        || item(text).is_some()
        || is_table_start(lines, j)
}

fn paragraph(lines: &[Line], start: usize, out: &mut String) -> usize {
    let mut text = lines[start].text.to_owned();
    let mut j = start + 1;
    while j < lines.len() && !starts_block(lines, j) {
        text.push('\n');
        text.push_str(lines[j].text);
        j += 1;
    }
    out.push_str("<p>");
    inline(&text, out);
    out.push_str("</p>\n");
    j
}

/// Elementos de línea: código, enlaces, negrita, tachado y cursiva.
fn inline(source: &str, out: &mut String) {
    let s: Vec<char> = source.chars().collect();
    let mut inliner = Inliner {
        s: &s,
        depth: 0,
        found: [None; 6],
    };
    inliner.range(0, s.len(), out);
}

/// Marca que cierra un elemento de línea.
#[derive(Clone, Copy)]
enum Close {
    Code,
    Label,
    Url,
    Bold,
    Strike,
    Italic,
}

struct Inliner<'a> {
    s: &'a [char],
    depth: usize,
    /// Última búsqueda de cada [`Close`]: desde dónde y el primer cierre (o el final). Se avanza de izquierda a
    /// derecha, así que cada marca recorre el texto una vez; sin esto, miles de aperturas sin cierre lo recorren
    /// entero una por una.
    found: [Option<(usize, usize)>; 6],
}

/// Anidamiento máximo de marcas: una línea hecha a propósito no puede agotar la pila.
const MAX_INLINE_DEPTH: usize = 64;

impl Inliner<'_> {
    /// Primer cierre en `from..to`. `to` es el final o el comienzo de otro cierre: nunca parte un `**` en dos.
    fn find(&mut self, close: Close, from: usize, to: usize) -> Option<usize> {
        let last = self.found[close as usize];
        let at = match last.filter(|&(searched, at)| searched <= from && from <= at) {
            Some((_, at)) => at,
            None => {
                let end = self.s.len();
                let at = (from..end).find(|&k| self.closes(close, k)).unwrap_or(end);
                self.found[close as usize] = Some((from, at));
                at
            }
        };
        (at < to).then_some(at)
    }

    fn closes(&self, close: Close, k: usize) -> bool {
        let s = self.s;
        match close {
            Close::Code => s[k] == '`',
            Close::Label => s[k] == ']',
            Close::Url => s[k] == ')',
            Close::Bold => s[k..].starts_with(&['*', '*']),
            Close::Strike => s[k..].starts_with(&['~', '~']),
            // No pegado a otro asterisco ni precedido de espacio. Hay al menos la apertura antes de `k`.
            Close::Italic => {
                s[k] == '*' && s[k - 1] != '*' && !is_white(s[k - 1]) && s.get(k + 1) != Some(&'*')
            }
        }
    }

    fn range(&mut self, from: usize, to: usize, out: &mut String) {
        let mut i = from;
        while i < to {
            match self.token(i, to, out) {
                Some(next) => i = next,
                None => {
                    escape_char(out, self.s[i]);
                    i += 1;
                }
            }
        }
    }

    fn wrap(&mut self, out: &mut String, tag: &str, from: usize, to: usize) {
        let _ = write!(out, "<{tag}>");
        self.depth += 1;
        self.range(from, to, out);
        self.depth -= 1;
        let _ = write!(out, "</{tag}>");
    }

    /// Escribe el elemento que empieza en `i` y devuelve la posición siguiente.
    fn token(&mut self, i: usize, to: usize, out: &mut String) -> Option<usize> {
        let s = self.s;
        let c = s[i];
        let starts = |mark: &[char]| s[i..to].starts_with(mark);
        if self.depth >= MAX_INLINE_DEPTH {
            return None;
        }
        if c == '`' {
            let close = self
                .find(Close::Code, i + 1, to)
                .filter(|&close| close > i + 1)?;
            out.push_str("<code>");
            s[i + 1..close].iter().for_each(|&c| escape_char(out, c));
            out.push_str("</code>");
            Some(close + 1)
        } else if c == '[' {
            self.link(i, to, out)
        } else if starts(&['*', '*']) || starts(&['~', '~']) {
            let (mark, tag) = if c == '*' {
                (Close::Bold, "b")
            } else {
                (Close::Strike, "s")
            };
            let close = self.find(mark, i + 2, to).filter(|&close| close > i + 2)?;
            self.wrap(out, tag, i + 2, close);
            Some(close + 2)
        } else if c == '*' && i + 1 < to && !is_white(s[i + 1]) {
            let close = self.find(Close::Italic, i + 2, to)?;
            self.wrap(out, "i", i + 1, close);
            Some(close + 1)
        } else {
            None
        }
    }

    fn link(&mut self, i: usize, to: usize, out: &mut String) -> Option<usize> {
        let label_end = self.find(Close::Label, i + 1, to)?;
        if label_end + 1 >= to || self.s[label_end + 1] != '(' {
            return None;
        }
        let url_end = self.find(Close::Url, label_end + 2, to)?;
        let url: String = self.s[label_end + 2..url_end].iter().collect();
        let url = url.trim_matches(|c: char| c <= ' ');
        let lower = url.to_lowercase();
        let web = lower.starts_with("http://") || lower.starts_with("https://");
        if web {
            out.push_str("<a href=\"");
            escape_into(out, url);
            out.push_str("\">");
        }
        self.depth += 1;
        self.range(i + 1, label_end, out);
        self.depth -= 1;
        if web {
            out.push_str("</a>");
        }
        Some(url_end + 1)
    }
}

fn escape_char(out: &mut String, c: char) {
    match c {
        '&' => out.push_str("&amp;"),
        '<' => out.push_str("&lt;"),
        '>' => out.push_str("&gt;"),
        '"' => out.push_str("&quot;"),
        _ => out.push(c),
    }
}

fn escape_into(out: &mut String, text: &str) {
    text.chars().for_each(|c| escape_char(out, c));
}
