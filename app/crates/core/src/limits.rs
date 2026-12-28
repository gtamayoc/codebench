//! Límites de cada parámetro: se proponen a partir del texto de restricciones y con ellos se crean los casos juez.

use std::collections::HashMap;
use std::fmt;

use serde::{Deserialize, Serialize};

use crate::problem::{ParamKind, Signature};

/// Tamaño máximo de un arreglo, una lista, un árbol o un texto.
pub const MAX_SIZE: i64 = 100_000;
/// Caracteres que puede sumar un `String[]`.
const MAX_CHARS: i64 = 1_000_000;

#[derive(Clone, Copy, Debug, PartialEq, Serialize, Deserialize)]
pub struct Range {
    pub min: i64,
    pub max: i64,
}

impl Range {
    pub fn new(min: i64, max: i64) -> Self {
        Self { min, max }
    }

    fn span(self) -> i64 {
        self.max - self.min + 1
    }
}

/// Qué campos hay depende del tipo del parámetro; los que no aplican son `None`.
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Limits {
    pub name: String,
    pub kind: ParamKind,
    /// Elementos de un arreglo o nodos.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub size: Option<Range>,
    /// Valor de cada entero.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub value: Option<Range>,
    /// Longitud de cada texto.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub length: Option<Range>,
    /// Caracteres de cada texto; `a-z` es un tramo.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub alphabet: Option<String>,
    #[serde(default)]
    pub sorted: bool,
    #[serde(default)]
    pub unique: bool,
    /// Campos que no se leyeron de las restricciones, o que se recortaron.
    #[serde(default)]
    pub unconfirmed: Vec<String>,
}

/// Por qué no vale un límite o lo que se pide generar.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Reason {
    /// El mínimo supera al máximo.
    Range,
    /// Un valor no cabe en un entero de 32 bits.
    Int,
    Size,
    /// Un `String[]` sumaría demasiados caracteres.
    Chars,
    Alphabet,
    /// Sin repetidos hacen falta tantos valores como elementos.
    Unique,
    /// Los límites no son los de la firma.
    Signature,
    /// Cuántos casos se piden.
    Count,
    /// El límite de tiempo.
    Time,
}

impl Reason {
    /// La clave del aviso en `app/i18n`.
    pub fn text_key(self) -> &'static str {
        match self {
            Self::Range => "judge.error.range",
            Self::Int => "judge.error.int",
            Self::Size => "judge.error.size",
            Self::Chars => "judge.error.chars",
            Self::Alphabet => "judge.error.alphabet",
            Self::Unique => "judge.error.unique",
            Self::Signature => "judge.error.signature",
            Self::Count => "judge.error.count",
            Self::Time => "judge.error.time",
        }
    }
}

/// Qué parámetro tiene un límite no válido y por qué. El nombre va vacío si el problema es de todos.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Invalid {
    pub name: String,
    pub reason: Reason,
}

impl fmt::Display for Invalid {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        if !self.name.is_empty() {
            write!(f, "{}: ", self.name)?;
        }
        f.write_str(self.reason.text_key())
    }
}

impl std::error::Error for Invalid {}

impl From<Reason> for Invalid {
    fn from(reason: Reason) -> Self {
        Self {
            name: String::new(),
            reason,
        }
    }
}

impl Limits {
    fn of(name: &str, kind: ParamKind) -> Self {
        let (sized, numeric, textual) = match kind {
            ParamKind::Int => (false, true, false),
            ParamKind::Boolean => (false, false, false),
            ParamKind::String => (false, false, true),
            ParamKind::IntArray | ParamKind::ListNode | ParamKind::TreeNode => (true, true, false),
            ParamKind::BooleanArray => (true, false, false),
            ParamKind::StringArray => (true, false, true),
        };
        Self {
            name: name.to_owned(),
            kind,
            size: sized.then(|| Range::new(1, 100)),
            value: numeric.then(|| Range::new(-1_000, 1_000)),
            length: textual.then(|| Range::new(1, 100)),
            alphabet: textual.then(|| "a-z".to_owned()),
            sorted: false,
            unique: false,
            unconfirmed: Vec::new(),
        }
    }

    /// «Ordenado» y «sin repetidos» solo tienen sentido en una secuencia de enteros.
    pub fn is_sequence(&self) -> bool {
        matches!(self.kind, ParamKind::IntArray | ParamKind::ListNode)
    }

    fn check(&self) -> Result<(), Reason> {
        let ranges = [self.size, self.value, self.length];
        if ranges.iter().flatten().any(|r| r.min > r.max) {
            return Err(Reason::Range);
        }
        let int = i64::from(i32::MIN)..=i64::from(i32::MAX);
        if self
            .value
            .is_some_and(|r| !int.contains(&r.min) || !int.contains(&r.max))
        {
            return Err(Reason::Int);
        }
        let sizes = [self.size, self.length];
        if sizes
            .iter()
            .flatten()
            .any(|r| r.min < 0 || r.max > MAX_SIZE)
        {
            return Err(Reason::Size);
        }
        if let (Some(size), Some(length)) = (self.size, self.length)
            && size.max * length.max > MAX_CHARS
        {
            return Err(Reason::Chars);
        }
        if self
            .alphabet
            .as_ref()
            .is_some_and(|a| expand(a).is_empty() || a.chars().any(char::is_control))
        {
            return Err(Reason::Alphabet);
        }
        if self.unique
            && let (Some(size), Some(value)) = (self.size, self.value)
            && value.span() < size.max
        {
            return Err(Reason::Unique);
        }
        Ok(())
    }
}

/// Los límites tienen que ser los de la firma, en su orden.
///
/// # Errors
/// El primer límite que no corresponde a la firma, que no vale o que pide más de lo que se genera.
pub fn validate(limits: &[Limits], signature: &Signature) -> Result<(), Invalid> {
    // `zip` se pararía en silencio si la firma tuviera menos tipos que nombres.
    let sizes = [signature.names.len(), signature.types.len()];
    if sizes != [limits.len(); 2] {
        return Err(Reason::Signature.into());
    }
    let parameters = signature.names.iter().zip(&signature.types);
    for (limit, (name, kind)) in limits.iter().zip(parameters) {
        let invalid = |reason| Invalid {
            name: limit.name.clone(),
            reason,
        };
        let expected = Limits::of(name, *kind);
        let same = limit.name == expected.name
            && limit.kind == expected.kind
            && limit.size.is_some() == expected.size.is_some()
            && limit.value.is_some() == expected.value.is_some()
            && limit.length.is_some() == expected.length.is_some()
            && limit.alphabet.is_some() == expected.alphabet.is_some();
        if !same {
            return Err(invalid(Reason::Signature));
        }
        limit.check().map_err(invalid)?;
    }
    Ok(())
}

/// Los caracteres de `a-z0-9_`: un guion entre dos letras o cifras es un tramo.
pub fn expand(alphabet: &str) -> Vec<char> {
    let chars: Vec<char> = alphabet.chars().collect();
    let mut out = Vec::new();
    let mut i = 0;
    while i < chars.len() {
        let end = chars.get(i + 2).copied();
        match end {
            Some(end)
                if chars[i + 1] == '-'
                    && chars[i].is_ascii_alphanumeric()
                    && end.is_ascii_alphanumeric()
                    && chars[i] <= end =>
            {
                out.extend(chars[i]..=end);
                i += 3;
            }
            _ => {
                out.push(chars[i]);
                i += 1;
            }
        }
    }
    let mut seen = std::collections::HashSet::new();
    out.retain(|c| seen.insert(*c));
    out
}

// ── Lectura de las restricciones ─────────────────────────────────

/// Los límites de cada parámetro. Lo que no se reconoce queda con un valor por defecto y en `unconfirmed`.
pub fn detect(signature: &Signature, constraints: &str) -> Vec<Limits> {
    let text = normalize(constraints);
    let facts = Facts::read(&text);
    let lines: Vec<String> = text.lines().map(str::to_lowercase).collect();
    let params = signature.names.iter().zip(&signature.types);
    params
        .map(|(name, kind)| {
            let mut limits = Limits::of(name, *kind);
            // Cómo nombra el enunciado el tamaño, cada valor y la longitud de cada texto.
            let own = format!("{name}.length");
            let [size, value, length] = match kind {
                ParamKind::Int => [vec![], vec![name.clone()], vec![]],
                ParamKind::Boolean => [vec![], vec![], vec![]],
                ParamKind::String => [vec![], vec![], vec![own]],
                ParamKind::IntArray => [vec![own], vec![format!("{name}[i]")], vec![]],
                ParamKind::BooleanArray => [vec![own], vec![], vec![]],
                ParamKind::StringArray => [vec![own], vec![], vec![format!("{name}[i].length")]],
                ParamKind::ListNode | ParamKind::TreeNode => {
                    [vec![own, "#nodes".into()], vec!["#val".into()], vec![]]
                }
            };
            let mut unconfirmed = Vec::new();
            let int = Range::new(i32::MIN.into(), i32::MAX.into());
            let count = Range::new(0, MAX_SIZE);
            let mut fill = |field: &mut Option<Range>, label: &str, keys: &[String], cap| {
                if let Some(range) = field
                    && !facts.apply(range, keys, cap)
                {
                    unconfirmed.push(label.to_owned());
                }
            };
            fill(&mut limits.size, "size", &size, count);
            fill(&mut limits.value, "value", &value, int);
            fill(&mut limits.length, "length", &length, count);

            // Una frase habla de este parámetro si lo nombra o si no hay otro del mismo tipo.
            let alone = signature.types.iter().filter(|k| *k == kind).count() == 1;
            let lower = name.to_lowercase();
            let about = |line: &String| alone || mentions(line, &lower);
            if limits.is_sequence() {
                limits.sorted = lines.iter().any(|l| about(l) && says_sorted(l));
                limits.unique = lines
                    .iter()
                    .any(|l| about(l) && says_unique(l, mentions(l, &lower)));
            }
            if let Some(alphabet) = &mut limits.alphabet {
                let found = lines
                    .iter()
                    .zip(text.lines())
                    .find_map(|(lower, line)| about(lower).then(|| alphabet_of(lower, line))?);
                match found {
                    Some(found) => *alphabet = found,
                    None => unconfirmed.push("alphabet".into()),
                }
            }
            if limits.unique
                && let (Some(size), Some(value)) = (&mut limits.size, limits.value)
                && value.span() < size.max
            {
                size.max = value.span();
                size.min = size.min.min(size.max);
                unconfirmed.push("size".into());
            }
            unconfirmed.dedup();
            limits.unconfirmed = unconfirmed;
            limits
        })
        .collect()
}

/// Deja una sola forma de escribir cada símbolo: `≤`, `10<sup>4</sup>`, `10⁴`, acentos graves…
fn normalize(text: &str) -> String {
    let mut out = text.to_owned();
    for (from, to) in [
        ("<sup>", "^"),
        ("</sup>", ""),
        ("&lt;", "<"),
        ("&gt;", ">"),
        ("&nbsp;", " "),
        ("\u{a0}", " "),
        ("\\leq", "<="),
        ("\\le", "<="),
        ("\\geq", ">="),
        ("\\ge", ">="),
        ("≤", "<="),
        ("⩽", "<="),
        ("≥", ">="),
        ("⩾", ">="),
        ("−", "-"),
        ("×", "*"),
        ("·", "*"),
        ("\\_", "_"),
        ("\\*", "*"),
        ("\\[", "["),
        ("\\]", "]"),
        ("**", ""),
        ("`", ""),
        ("$", ""),
    ] {
        out = out.replace(from, to);
    }
    const POWERS: &str = "⁰¹²³⁴⁵⁶⁷⁸⁹";
    let mut result = String::with_capacity(out.len());
    let mut raised = false;
    for c in out.chars() {
        match POWERS.chars().position(|p| p == c) {
            Some(digit) => {
                if !raised {
                    result.push('^');
                }
                raised = true;
                result.push_str(&digit.to_string());
            }
            None => {
                raised = false;
                result.push(c);
            }
        }
    }
    result
}

#[derive(Clone, Copy, Debug, Default)]
struct Bounds {
    min: Option<i64>,
    max: Option<i64>,
    /// El máximo es el de otra variable (`k <= nums.length <= 100`): no basta con respetarlo.
    loose: bool,
}

/// Lo que dicen las restricciones de cada expresión (`nums.length`, `nums[i]`, `k`).
#[derive(Default)]
struct Facts {
    bounds: HashMap<String, Bounds>,
    /// `n == nums.length`
    equal: Vec<(String, String)>,
}

#[derive(Clone, Copy, PartialEq)]
enum Op {
    Less,
    LessEqual,
    Greater,
    GreaterEqual,
    Equal,
}

impl Facts {
    fn read(text: &str) -> Self {
        let mut facts = Self::default();
        for line in text.lines() {
            let line = line.trim().trim_start_matches(['*', '•']).trim();
            let line = line.strip_prefix("- ").unwrap_or(line);
            let line = line.trim_end_matches(['.', ';', ',']);
            // «1 <= n <= 9, 0 <= k <= 9» son dos restricciones; «1 <= m, n <= 9» es una.
            let pieces: Vec<&str> = line.split([',', ';']).collect();
            let shared = split_comparison(pieces[0]).1.len() == 1
                && number(split_comparison(pieces[0]).0[0]).is_some()
                && split_comparison(pieces[pieces.len() - 1])
                    .0
                    .last()
                    .is_some_and(|last| number(last).is_some());
            if pieces.len() > 1 && !shared && pieces.iter().all(|p| p.contains(['<', '>', '='])) {
                pieces.iter().for_each(|piece| facts.comparison(piece));
            } else if line.contains(['<', '>', '=']) {
                facts.comparison(line);
            } else {
                facts.sentence(line);
            }
        }
        facts
    }

    fn comparison(&mut self, line: &str) {
        let (parts, ops) = split_comparison(line);
        let numbers: Vec<Option<i64>> = parts.iter().map(|p| number(p)).collect();
        let names: Vec<Vec<String>> = parts
            .iter()
            .zip(&numbers)
            .map(|(part, number)| match number {
                Some(_) => Vec::new(),
                None => expressions(part),
            })
            .collect();
        for (i, ops) in ops.iter().enumerate() {
            if *ops == Op::Equal {
                for left in &names[i] {
                    for right in &names[i + 1] {
                        self.equal.push((left.clone(), right.clone()));
                    }
                }
            }
        }
        for (i, own) in names.iter().enumerate().filter(|(_, own)| !own.is_empty()) {
            let mut found = Bounds::default();
            // Hacia cada lado hasta el primer número, mientras las comparaciones apunten igual.
            for right in [false, true] {
                let mut at = i;
                let mut strict = false;
                let mut upward = None;
                let mut crossed = false;
                loop {
                    let op = if right {
                        ops.get(at)
                    } else {
                        at.checked_sub(1).and_then(|j| ops.get(j))
                    };
                    let Some(op) = op else { break };
                    let grows = match op {
                        Op::Less | Op::LessEqual => Some(right),
                        Op::Greater | Op::GreaterEqual => Some(!right),
                        Op::Equal => None,
                    };
                    if upward.is_some() && grows.is_some() && upward != grows {
                        break;
                    }
                    upward = upward.or(grows);
                    strict |= matches!(op, Op::Less | Op::Greater);
                    at = if right { at + 1 } else { at - 1 };
                    if let Some(value) = numbers[at] {
                        let step = i64::from(strict);
                        if upward != Some(false) {
                            found.max = Some(value - step);
                            found.loose |= crossed;
                        }
                        if upward != Some(true) {
                            found.min = Some(value + step);
                        }
                        break;
                    }
                    crossed = true;
                }
            }
            for name in own {
                self.add(name, found);
            }
        }
    }

    /// Frases de LeetCode sin comparación: «The number of nodes in the list is in the range [0, 5000]».
    fn sentence(&mut self, line: &str) {
        let lower = line.to_lowercase();
        let counts = ["number", "número", "numero", "cantidad"];
        let about_nodes = (lower.contains("node") || lower.contains("nodo"))
            && counts.iter().any(|word| lower.contains(word));
        if let Some((name, range)) = bracketed(line) {
            let key = if about_nodes {
                "#nodes".to_owned()
            } else {
                expression(name)
            };
            self.add(
                &key,
                Bounds {
                    min: Some(range.min),
                    max: Some(range.max),
                    loose: false,
                },
            );
        } else if about_nodes && let Some(last) = line.split_whitespace().last() {
            self.equal.push(("#nodes".into(), expression(last)));
        }
    }

    fn add(&mut self, name: &str, found: Bounds) {
        if found.min.is_none() && found.max.is_none() {
            return;
        }
        let known = self.bounds.entry(name.to_owned()).or_default();
        // Entre dos límites vale el más estricto.
        known.min = known.min.max(found.min);
        if let Some(max) = found.max
            && known.max.is_none_or(|old| max < old)
        {
            known.max = Some(max);
            known.loose = found.loose;
        }
    }

    fn of(&self, name: &str) -> Option<Bounds> {
        let aliases = self.equal.iter().filter_map(|(a, b)| {
            (a == name)
                .then_some(b)
                .or_else(|| (b == name).then_some(a))
        });
        std::iter::once(name)
            .chain(aliases.map(String::as_str))
            .find_map(|name| self.bounds.get(name).copied())
    }

    /// Pone los límites conocidos en `range`. `false` si falta alguno o hubo que recortarlo.
    fn apply(&self, range: &mut Range, names: &[String], cap: Range) -> bool {
        let Some(found) = names.iter().find_map(|name| self.of(name)) else {
            return false;
        };
        let mut sure = !found.loose && found.min.is_some() && found.max.is_some();
        let mut bound = |value: Option<i64>, default: i64| {
            value.map_or(default, |value| {
                let kept = value.clamp(cap.min, cap.max);
                sure &= kept == value;
                kept
            })
        };
        let min = bound(found.min, range.min);
        let max = bound(found.max, range.max);
        match (found.min, found.max) {
            (Some(_), None) => *range = Range::new(min, max.max(min)),
            (None, Some(_)) => *range = Range::new(min.min(max), max),
            _ if min > max => return false,
            _ => *range = Range::new(min, max),
        }
        sure
    }
}

fn split_comparison(line: &str) -> (Vec<&str>, Vec<Op>) {
    let bytes = line.as_bytes();
    let (mut parts, mut ops) = (Vec::new(), Vec::new());
    let (mut start, mut i) = (0, 0);
    while i < bytes.len() {
        let wide = bytes.get(i + 1) == Some(&b'=');
        let op = match bytes[i] {
            b'<' if wide => Op::LessEqual,
            b'<' => Op::Less,
            b'>' if wide => Op::GreaterEqual,
            b'>' => Op::Greater,
            b'=' => Op::Equal,
            _ => {
                i += 1;
                continue;
            }
        };
        parts.push(line[start..i].trim());
        ops.push(op);
        i += if wide { 2 } else { 1 };
        start = i;
    }
    parts.push(line[start..].trim());
    (parts, ops)
}

/// Las expresiones de «nums1.length, nums2.length» o «m and n».
fn expressions(part: &str) -> Vec<String> {
    part.replace(" and ", ",")
        .replace(" y ", ",")
        .split(',')
        .map(expression)
        .filter(|name| !name.is_empty())
        .collect()
}

/// `len(s)`, `|s|` y `s.size()` pasan a `s.length`; `nums[j]`, a `nums[i]`; `Node.val`, a `#val`.
fn expression(text: &str) -> String {
    let mut name: String = text.chars().filter(|c| !c.is_whitespace()).collect();
    name = name
        .replace(".length()", ".length")
        .replace(".size()", ".length");
    if let Some(inner) = name.strip_suffix(".size") {
        name = format!("{inner}.length");
    }
    let wrapped = name
        .strip_prefix("len(")
        .and_then(|rest| rest.strip_suffix(')'))
        .or_else(|| {
            name.strip_prefix('|')
                .and_then(|rest| rest.strip_suffix('|'))
        });
    if let Some(inner) = wrapped {
        name = format!("{inner}.length");
    }
    if name.to_lowercase().ends_with(".val") {
        return "#val".into();
    }
    if let (Some(open), Some(close)) = (name.find('['), name.find(']'))
        && open < close
        && name[open + 1..close].chars().all(char::is_alphanumeric)
    {
        name.replace_range(open + 1..close, "i");
    }
    name
}

/// «… range [0, 5000]»: lo que hay antes y el rango.
fn bracketed(line: &str) -> Option<(&str, Range)> {
    let open = line.find('[')?;
    let close = open + line[open..].find(']')?;
    let (min, max) = line[open + 1..close].split_once(", ").or_else(|| {
        line[open + 1..close]
            .split_once(',')
            .filter(|(_, max)| max.len() != 3)
    })?;
    let range = Range::new(number(min)?, number(max)?);
    let name = line.split_whitespace().next()?;
    Some((name, range))
}

/// `10^4`, `5 * 10^4`, `2^31 - 1`, `-1,000`. `None` si no es solo un número o si el resultado no cabe en `i128`.
fn number(text: &str) -> Option<i64> {
    let compact: Vec<char> = text.chars().filter(|c| !c.is_whitespace()).collect();
    let mut reader = Number {
        text: &compact,
        at: 0,
    };
    let sign = if reader.take('-') { -1 } else { 1 };
    let mut total = reader.product()?.checked_mul(sign)?;
    while reader.at < compact.len() {
        let term = if reader.take('+') {
            reader.product()?
        } else if reader.take('-') {
            -reader.product()?
        } else {
            return None;
        };
        // `checked_add`: en release la suma daría la vuelta en silencio y el límite saldría mal.
        total = total.checked_add(term)?;
    }
    Some(total.clamp(i64::MIN.into(), i64::MAX.into()) as i64)
}

struct Number<'a> {
    text: &'a [char],
    at: usize,
}

impl Number<'_> {
    fn take(&mut self, wanted: char) -> bool {
        let found = self.text.get(self.at) == Some(&wanted);
        self.at += usize::from(found);
        found
    }

    fn product(&mut self) -> Option<i128> {
        let mut total = self.power()?;
        while self.take('*') {
            total = total.checked_mul(self.power()?)?;
        }
        Some(total)
    }

    fn power(&mut self) -> Option<i128> {
        let base = self.integer()?;
        if self.take('e') || self.take('E') {
            let exponent = u32::try_from(self.integer()?).ok()?;
            return base.checked_mul(10i128.checked_pow(exponent)?);
        }
        if self.take('^') {
            return base.checked_pow(u32::try_from(self.integer()?).ok()?);
        }
        Some(base)
    }

    fn integer(&mut self) -> Option<i128> {
        let digit = |at: usize| self.text.get(at).filter(|c| c.is_ascii_digit());
        let mut digits = String::new();
        let mut at = self.at;
        while let Some(c) = digit(at) {
            digits.push(*c);
            at += 1;
            // Separador de miles: exactamente tres cifras detrás.
            let separator = matches!(self.text.get(at), Some(',' | '.' | '_'));
            if separator
                && digits.len() <= 15
                && (1..=3).all(|i| digit(at + i).is_some())
                && digit(at + 4).is_none()
            {
                at += 1;
            }
        }
        self.at = at;
        digits.parse().ok()
    }
}

fn mentions(line: &str, name: &str) -> bool {
    line.split(|c: char| !c.is_alphanumeric() && c != '_')
        .any(|word| word == name)
}

fn says_sorted(line: &str) -> bool {
    let down = [
        "descending",
        "non-increasing",
        "decreasing order",
        "descendente",
        "decreciente",
    ];
    (line.contains("sorted") || line.contains("ordenad"))
        && (line.contains("non-decreasing") || !down.iter().any(|word| line.contains(word)))
}

fn says_unique(line: &str, named: bool) -> bool {
    let words = ["unique", "distinct", "únic", "distint", "sin repet"];
    let subjects = [
        "integers",
        "elements",
        "values",
        "numbers",
        "enteros",
        "elementos",
        "valores",
        "números",
    ];
    words.iter().any(|word| line.contains(word))
        && (named || subjects.iter().any(|word| line.contains(word)))
}

/// «s consists of lowercase English letters», «solo contiene '(' y ')'».
fn alphabet_of(lower: &str, line: &str) -> Option<String> {
    let has = |words: &[&str]| words.iter().any(|word| lower.contains(word));
    if !has(&[
        "consist", "contain", "compuest", "compone", "formad", "contien", "solo", "only",
    ]) {
        return None;
    }
    let mut out = String::new();
    // Los apóstrofos de «it's» no abren una lista: se exige un cierre y que no haya palabras dentro.
    for quote in ['\'', '"'] {
        let mut pieces = line.split(quote).skip(1);
        while let (Some(inside), Some(_)) = (pieces.next(), pieces.next()) {
            if inside.chars().count() == 1 || !inside.contains(char::is_alphanumeric) {
                out.push_str(inside);
            }
        }
    }
    let every = has(&["alphanumeric", "alfanumér"]);
    let (low, up) = (
        has(&["lowercase", "minúscula"]),
        has(&["uppercase", "mayúscula"]),
    );
    let letters = has(&["letters", "letras"]) && !low && !up;
    let ranges = [
        (low || letters || every, "a-z"),
        (up || letters || every, "A-Z"),
        (has(&["digit", "dígito"]) || every, "0-9"),
        (has(&["space", "espacio"]), " "),
        (has(&["symbol", "símbolo"]), "!#$%&*+,.:;?@"),
    ];
    let words: String = ranges
        .iter()
        .filter(|(on, _)| *on)
        .map(|(_, r)| *r)
        .collect();
    // Un guion literal, al final: entre dos letras sería un tramo.
    let literal = out.contains('-');
    out.retain(|c| c != '-');
    let mut alphabet = words + &out;
    if literal {
        alphabet.push('-');
    }
    (!alphabet.is_empty()).then_some(alphabet)
}

#[cfg(test)]
mod tests {
    use super::number;

    #[test]
    fn number_reads_sums_and_products() {
        assert_eq!(number("2*3+4"), Some(10));
    }

    #[test]
    fn number_rejects_a_sum_that_does_not_fit_instead_of_wrapping() {
        let big = "9".repeat(38);
        assert_eq!(number(&format!("{big}+{big}")), None);
    }
}
