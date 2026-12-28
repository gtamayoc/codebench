#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    reason = "las pruebas de integración fallan con el mensaje de unwrap/expect/panic"
)]
//! Los límites de cada parámetro: lo que se lee de las restricciones y lo que se rechaza.

use codebench_core::i18n::Texts;
use codebench_core::limits::{Limits, Range, Reason, detect, expand, validate};
use codebench_core::problem::Signature;

fn signature(text: &str) -> Signature {
    Signature::parse(text, "").unwrap().unwrap()
}

fn one(signature_text: &str, constraints: &str) -> Limits {
    detect(&signature(signature_text), constraints).remove(0)
}

fn range(min: i64, max: i64) -> Option<Range> {
    Some(Range::new(min, max))
}

#[test]
fn lee_las_restricciones_de_two_sum() {
    let two_sum = signature("nums: int[]\ntarget: int\n-> int[]");
    let limits = detect(
        &two_sum,
        "- `2 <= nums.length <= 10^4`\n- `-10^9 <= nums[i] <= 10^9`\n- `-10^9 <= target <= 10^9`\n- Only one valid answer exists.",
    );
    assert_eq!(limits[0].size, range(2, 10_000));
    assert_eq!(limits[0].value, range(-1_000_000_000, 1_000_000_000));
    assert_eq!(limits[1].value, range(-1_000_000_000, 1_000_000_000));
    assert!(
        limits.iter().all(|l| l.unconfirmed.is_empty()),
        "{limits:?}"
    );
    assert!(!limits[0].sorted && !limits[0].unique);
    assert_eq!(validate(&limits, &two_sum), Ok(()));
}

#[test]
fn reconoce_cada_forma_de_escribir_un_limite() {
    for (text, min, max) in [
        ("1 <= nums.length <= 10^4", 1, 10_000),
        ("1 ≤ nums.length ≤ 10⁴", 1, 10_000),
        ("1 <= nums.length <= 10<sup>4</sup>", 1, 10_000),
        ("0 <= nums.length <= 5 * 10^4", 0, 50_000),
        ("1 <= nums.length <= 1,000", 1, 1_000),
        ("1 <= nums.length <= 100.000", 1, 100_000),
        ("1 <= |nums| <= 3e4", 1, 30_000),
        ("0 < nums.length < 100", 1, 99),
        ("100 >= nums.length >= 1", 1, 100),
        ("1 <= len(nums) <= 8.", 1, 8),
        ("n == nums.length\n1 <= n <= 300", 1, 300),
        ("1 <= nums.length, k <= 20", 1, 20),
        ("0 <= k <= 5, 1 <= nums.length <= 7", 1, 7),
    ] {
        let found = one("nums: int[]\n-> int", text);
        assert_eq!(found.size, range(min, max), "{text}");
        assert!(!found.unconfirmed.contains(&"size".into()), "{text}");
        // El rango de valores no se dijo: se propone uno y se avisa.
        assert_eq!(found.unconfirmed, ["value"], "{text}");
    }
    let found = one("x: int\n-> int", "-2^31 <= x <= 2^31 - 1");
    assert_eq!(found.value, range(i32::MIN.into(), i32::MAX.into()));
    assert!(found.unconfirmed.is_empty());
}

#[test]
fn reconoce_textos_listas_y_arboles() {
    let s = one(
        "s: String\n-> boolean",
        "0 <= s.length <= 5 * 10^4\ns consists of English letters, digits, symbols and spaces.",
    );
    assert_eq!(s.length, range(0, 50_000));
    assert_eq!(s.alphabet.as_deref(), Some("a-zA-Z0-9 !#$%&*+,.:;?@"));
    assert!(s.unconfirmed.is_empty(), "{s:?}");

    let brackets = one(
        "s: String\n-> boolean",
        "s consists of parentheses only '()[]{}'.",
    );
    assert_eq!(brackets.alphabet.as_deref(), Some("()[]{}"));
    assert_eq!(brackets.unconfirmed, ["length"]);

    let words = one(
        "strs: String[]\n-> String",
        "1 <= strs.length <= 200\n0 <= strs[i].length <= 200\nstrs[i] consists of only lowercase English letters.",
    );
    assert_eq!((words.size, words.length), (range(1, 200), range(0, 200)));
    assert_eq!(words.alphabet.as_deref(), Some("a-z"));
    assert!(words.unconfirmed.is_empty());

    let lists = detect(
        &signature("list1: ListNode\nlist2: ListNode\n-> ListNode"),
        "The number of nodes in both lists is in the range [0, 50].\n-100 <= Node.val <= 100\nBoth list1 and list2 are sorted in non-decreasing order.",
    );
    for list in &lists {
        assert_eq!((list.size, list.value), (range(0, 50), range(-100, 100)));
        assert!(list.sorted && list.unconfirmed.is_empty(), "{list:?}");
    }

    let tree = one(
        "root: TreeNode\n-> int",
        "The number of nodes in the tree is n.\n1 <= n <= 10^4\n0 <= Node.val <= 9",
    );
    assert_eq!((tree.size, tree.value), (range(1, 10_000), range(0, 9)));

    let nums = one(
        "nums: int[]\n-> int",
        "1 <= nums.length <= 5000\n-10^4 <= nums[i] <= 10^4\nAll the integers in nums are unique.\nnums is sorted in ascending order.",
    );
    assert!(nums.sorted && nums.unique);
}

#[test]
fn lo_que_no_se_reconoce_queda_sin_confirmar() {
    let nothing = one("nums: int[]\n-> int", "Nada útil por aquí");
    assert_eq!(nothing.unconfirmed, ["size", "value"]);
    assert!(validate(&[nothing], &signature("nums: int[]\n-> int")).is_ok());

    // `k` depende de otro parámetro y el tamaño supera lo que se genera.
    let limits = detect(
        &signature("nums: int[]\nk: int\n-> int"),
        "1 <= k <= nums.length <= 10^6\n0 <= nums[i] <= 10^12",
    );
    assert_eq!(limits[0].size, range(1, 100_000));
    assert_eq!(limits[0].value, range(0, i32::MAX.into()));
    assert_eq!(limits[0].unconfirmed, ["size", "value"]);
    assert_eq!(limits[1].unconfirmed, ["value"]);
    let only_min = one("nums: int[]\n-> int", "2 <= nums.length\n1 <= nums[i] <= 3");
    assert_eq!(only_min.size, range(2, 100));
    assert_eq!(only_min.unconfirmed, ["size"]);
    // Una respuesta única no hace únicos los elementos.
    assert!(
        !one(
            "nums: int[]\n-> int",
            "The answer is guaranteed to be unique."
        )
        .unique
    );
}

#[test]
fn rechaza_los_limites_imposibles() {
    let nums = signature("nums: int[]\n-> int");
    let good = one("nums: int[]\n-> int", "");
    let reject = |change: &dyn Fn(&mut Limits)| {
        let mut limits = good.clone();
        change(&mut limits);
        validate(&[limits], &nums).unwrap_err().reason
    };
    assert_eq!(reject(&|l| l.size = range(5, 4)), Reason::Range);
    assert_eq!(reject(&|l| l.value = range(0, 1 << 31)), Reason::Int);
    assert_eq!(reject(&|l| l.size = range(1, 100_001)), Reason::Size);
    assert_eq!(reject(&|l| l.size = range(-1, 3)), Reason::Size);
    let crowded = |l: &mut Limits| {
        l.unique = true;
        l.value = range(1, 5);
    };
    assert_eq!(reject(&crowded), Reason::Unique);
    assert_eq!(reject(&|l| l.name = "otro".into()), Reason::Signature);
    assert_eq!(validate(&[], &nums).unwrap_err().reason, Reason::Signature);

    let words = signature("s: String[]\n-> int");
    let mut limits = one("s: String[]\n-> int", "");
    limits.alphabet = Some(String::new());
    assert_eq!(
        validate(&[limits.clone()], &words).unwrap_err().reason,
        Reason::Alphabet
    );
    limits.alphabet = Some("a-c".into());
    limits.size = range(1, 100_000);
    assert_eq!(
        validate(&[limits], &words).unwrap_err().reason,
        Reason::Chars
    );
}

#[test]
fn una_firma_con_menos_tipos_que_nombres_se_rechaza_sin_panico() {
    let mut short = signature("nums: int[]\nk: int\n-> int");
    let limits = detect(&short, "");
    short.types.pop();
    assert_eq!(
        validate(&limits, &short).unwrap_err().reason,
        Reason::Signature
    );
}

#[test]
fn cada_motivo_tiene_su_aviso() {
    let texts = Texts::new("es");
    for reason in [
        Reason::Range,
        Reason::Int,
        Reason::Size,
        Reason::Chars,
        Reason::Alphabet,
        Reason::Unique,
        Reason::Signature,
        Reason::Count,
        Reason::Time,
    ] {
        // Una clave sin texto se devuelve tal cual.
        assert_ne!(texts.get(reason.text_key()), reason.text_key());
    }
}

#[test]
fn un_tipo_desconocido_no_se_lee_como_un_arreglo() {
    let written = serde_json::to_string(&one("nums: int[]\n-> int", "")).unwrap();
    assert!(serde_json::from_str::<Limits>(&written).is_ok());
    let unknown = written.replace("int[]", "long[]");
    assert!(serde_json::from_str::<Limits>(&unknown).is_err());
}

#[test]
fn el_alfabeto_admite_tramos() {
    let text = |alphabet| expand(alphabet).into_iter().collect::<String>();
    assert_eq!(text("a-e01"), "abcde01");
    assert_eq!(text("()-"), "()-");
    assert_eq!(text("aab-ba"), "ab");
}
