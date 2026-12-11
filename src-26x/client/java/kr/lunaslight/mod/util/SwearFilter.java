package kr.lunaslight.mod.util;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 49-829차(사용자: "초성욕, ㅈ 등 의심되는 욕을 인터넷 다 뒤져서 하나하나 다 체크해야 해" - 사진: "시바"): 욕설 검사.
 *
 * <p>글 하나를 세 가지 모양으로 바꿔 본다.
 * <ol>
 *   <li><b>글자 풀기(N)</b>: 한글 낱글자를 초성/모음/받침으로 풀고(ㅆ→ㅅ, ㅐ→ㅔ, ㅒ→ㅖ, ㅢ→ㅣ로 비슷한 소리를 합침, 첫 ㅇ은 버림),
 *       띄어쓰기/숫자/기호는 버리고, 같은 글자가 이어지면 하나로 합친다. "시 1 발", "씨이이발", "ㅅㅣㅂㅏㄹ", "시ㅂ발"이 모두 같은 "ㅅㅣㅂㅏㄹ"이 된다.</li>
 *   <li><b>초성만(J)</b>: 따로 쓴 자음/모음 글자만 모으고(낱글자가 끼면 끊음) 초성 욕설(ㅅㅂ, ㅂㅅ, ㅈㄹ …)을 본다.
 *       낱글자를 풀어서 보면 "갓바"에서 ㅅㅂ이 나오는 식으로 잘못 잡으므로 일부러 따로 본다.</li>
 *   <li><b>영문(L)</b>: 알파벳만. 영어 욕설, 로마자 욕설(sibal), 한글을 영어 자판으로 친 것(tlqkf = 시발)을 본다.</li>
 * </ol>
 * 진짜 낱말과 겹치는 것(시발점, 시바견, 닥쳐오다…)은 {@link #EXCEPT}로 먼저 뺀다.
 */
public final class SwearFilter {
	private SwearFilter() {
	}

	private static final String INI = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ";
	private static final String VOW = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ";
	private static final String FIN = " ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ";
	/** 두벌식 자판: 초성/모음/받침 → 영문(소문자). */
	private static final String[] KEY_INI = {"r", "r", "s", "e", "e", "f", "a", "q", "q", "t", "t", "d", "w", "w", "c", "z", "x", "v", "g"};
	private static final String[] KEY_VOW = {"k", "o", "i", "o", "j", "p", "u", "p", "h", "hk", "ho", "hl", "y", "n", "nj", "np", "nl", "b", "m", "ml", "l"};
	private static final String[] KEY_FIN = {"", "r", "r", "rt", "s", "sw", "sg", "e", "f", "fr", "fa", "fq", "ft", "fx", "fv", "fg", "a", "q", "qt", "t", "t", "d", "w", "c", "z", "x", "v", "g"};

	/** 낱글자(호환 자모)는 NFKC 가 풀어 버리므로 NFC 로 합치고, 전각 영문/숫자만 직접 반각으로. */
	private static String fold(String s) {
		String t = Normalizer.normalize(s, Normalizer.Form.NFC);
		StringBuilder sb = new StringBuilder(t.length());
		for (int i = 0; i < t.length(); i++) {
			char c = t.charAt(i);
			if (c >= 0xFF01 && c <= 0xFF5E) {
				c = (char) (c - 0xFEE0);
			}
			sb.append(c);
		}
		return sb.toString();
	}

	private static char collapseCons(char c) {
		return switch (c) {
			case 'ㅆ' -> 'ㅅ';
			default -> c;
		};
	}

	private static char collapseVow(char c) {
		return switch (c) {
			case 'ㅐ' -> 'ㅔ';
			case 'ㅒ' -> 'ㅖ';
			case 'ㅢ' -> 'ㅣ';
			default -> c;
		};
	}

	private static void put(StringBuilder sb, char c) {
		if (sb.length() == 0 || sb.charAt(sb.length() - 1) != c) {
			sb.append(c);
		}
	}

	/**
	 * 글자 풀기(N). 낱글자 경계가 헷갈리지 않게 표시를 넣는다 - 받침 앞에 '_', 첫 소리가 ㅇ(안 읽는 자리)인 글자 앞에 '.'.
	 * ("좆"의 받침 ㅈ과 "조절"의 둘째 글자 ㅈ, "애미"와 "재미"가 같아지지 않게.) 같은 모음을 늘인 글자("시이이발")는 버린다.
	 */
	static String unpack(String s) {
		String t = fold(s).toLowerCase(Locale.ROOT);
		StringBuilder sb = new StringBuilder(t.length() * 3);
		for (int i = 0; i < t.length(); i++) {
			char c = t.charAt(i);
			if (c >= 0xAC00 && c <= 0xD7A3) {
				int idx = c - 0xAC00;
				int ini = idx / 588, vow = (idx % 588) / 28, fin = idx % 28;
				char v = collapseVow(VOW.charAt(vow));
				if (ini != 11) {
					put(sb, collapseCons(INI.charAt(ini)));
				} else {
					if (fin == 0 && sb.length() > 0 && sb.charAt(sb.length() - 1) == v) {
						continue;   // 늘임("시이이")
					}
					put(sb, '.');
				}
				put(sb, v);
				if (fin != 0) {
					sb.append('_');
					put(sb, collapseCons(FIN.charAt(fin)));
				}
			} else if (c >= 0x3131 && c <= 0x3163) {
				put(sb, c >= 0x314F ? collapseVow(c) : collapseCons(c));
			} else if (c >= 'a' && c <= 'z') {
				put(sb, c);
			}
		}
		return sb.toString();
	}

	/** 표시를 뺀 모양(낱글자로만 풀어 쓴 글 "ㅅㅣㅂㅏㄹ"용). */
	static String bare(String n) {
		return n.replace(".", "").replace("_", "");
	}

	/** 낱글자(자모)로만 쓴 덩어리인가(한글 완성 글자가 없음). */
	private static boolean allJamo(String p) {
		boolean any = false;
		for (int i = 0; i < p.length(); i++) {
			char c = p.charAt(i);
			if (c >= 0xAC00 && c <= 0xD7A3) {
				return false;
			}
			if (c >= 0x3131 && c <= 0x3163) {
				any = true;
			}
		}
		return any;
	}

	/** 초성만(J): 따로 쓴 자모만, 낱글자/알파벳이 끼면 '|'로 끊음. */
	static String jamoOnly(String s) {
		String t = fold(s);
		StringBuilder sb = new StringBuilder(t.length());
		for (int i = 0; i < t.length(); i++) {
			char c = t.charAt(i);
			if (c >= 0x3131 && c <= 0x3163) {
				put(sb, c >= 0x314F ? collapseVow(c) : collapseCons(c));
			} else if (c == ' ' || c == '\t' || c == '.' || c == '-' || c == '_' || c == '~' || c == '*' || (c >= '0' && c <= '9')) {
				// 낱글자 사이에 끼워 넣은 것으로 본다("ㅅ ㅂ", "ㅅ.ㅂ", "ㅅ1ㅂ")
			} else {
				put(sb, '|');
			}
		}
		return sb.toString();
	}

	/** 영문만(L). */
	static String latinOnly(String s) {
		String t = fold(s).toLowerCase(Locale.ROOT);
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < t.length(); i++) {
			char c = t.charAt(i);
			if (c >= 'a' && c <= 'z') {
				sb.append(c);
			}
		}
		return sb.toString();
	}

	/** 한글 낱말을 한글 자판 영문으로(시발 → tlqkf). */
	static String keyboard(String w) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < w.length(); i++) {
			char c = w.charAt(i);
			if (c < 0xAC00 || c > 0xD7A3) {
				return "";
			}
			int idx = c - 0xAC00;
			sb.append(KEY_INI[idx / 588]).append(KEY_VOW[(idx % 588) / 28]).append(KEY_FIN[idx % 28]);
		}
		return sb.toString();
	}

	// ==================== 낱말 ====================

	/**
	 * 한글 욕설(글자 풀기 모양으로 비교). 짧은 낱말은 진짜 낱말과 겹치는지 {@link #EXCEPT} 로 거른다.
	 * "씹", "보지", "자지", "새끼", "미친", "꺼져", "죽어", "졸라"처럼 평범한 글에 너무 자주 쓰이는 낱말은 홀로는 넣지 않고, 욕이 되는 꼴(씹새, 미친놈, 개새끼 …)만 넣었다.
	 */
	private static final String[] KO = {
			// 시발 - 소리가 같거나 비슷하게 바꾼 것
			// 첫 글자만 자음으로 쓴 것(ㅅ발, 씨ㅂ, ㅂ신 …)
			"ㅅ발", "ㅆ발", "ㅅ빨", "ㅅ바", "ㅅ벌", "ㅅ팔", "ㅂ신", "ㅈ랄", "ㅈ같", "ㅈ까", "ㅈ나", "ㅁ친놈", "ㅁ친년", "ㅅ끼",
			"시발", "씨발", "시빨", "씨빨", "시팔", "씨팔", "시벌", "씨벌", "시불", "씨불", "시블", "씨블", "씨바", "시바", "씨봉", "씨부럴", "시부럴", "씨부랄", "시부랄",
			"쉬발", "쉬빨", "쉬팔", "쉬벌", "슈발", "슈벌", "씨빠", "시빠", "씨앙", "싯발", "씻발", "씨바알", "시바알", "시바랄", "씨바랄", "시이바",
			"십발", "씹발", "씹새", "씹쌔", "씹년", "씹놈", "씹창", "씹구멍", "씹물", "씹질", "씹할", "씹덕", "씹보지", "씹치", "씹선비", "씹알", "씹쓰레기",
			"시발놈", "시발년", "시발새끼", "시발럼", "시발롬", "시발련", "시발넘",
			// 병신
			"병신", "븅신", "뱅신", "빙신", "병쉰", "벙신", "볍신", "병시나", "븅시나", "등신", "둥신", "머저리", "정박아", "병딱", "븅딱", "병맹",
			// 지랄
			"지랄", "지럴", "지롤", "지뢀", "염병", "옘병", "엠병", "육시랄", "육실할", "우라질", "제기랄",
			// 좆
			"좆", "좇같", "좃같", "조까", "좆까", "좇까", "좃까", "좆밥", "좃밥", "좆만", "좃만", "좆도", "좃도", "좆나", "좃나", "좇나", "존나", "존내", "존니", "조낸", "죠낸", "쫀나", "쫀내", "존냐",
			"좆빨", "좆물", "좆대가리", "좆병신", "좆망", "좆되", "좆됐", "좆돼", "좆소",
			// 새끼
			"개새끼", "개쉐", "개쉑", "개쌔끼", "개색기", "개색끼", "개세끼", "개쉐이", "개시키", "개섹기", "개자식", "개새키", "개샛키", "개새꺄", "개새캬", "개쓰레기",
			"쉐끼", "쒜끼", "새퀴", "새캬", "새꺄", "새갸", "섀끼", "새끼야", "새끼들아", "새끼냐", "이새끼", "저새끼", "니새끼", "너새끼", "네새끼", "미친새끼",
			"개년", "개놈", "개같", "개후레", "후레자식", "후레새끼", "호로새끼", "호로자식", "잡놈", "잡년", "찢어죽",
			// 미친
			"미친놈", "미친년", "미친넘", "미친것", "미친개", "미친새", "미친련", "미친눔", "미췬", "또라이", "똘아이", "돌아이", "돌았냐", "정신병자",
			// 부모/가족
			"니애미", "니에미", "니엄마", "니어미", "니애비", "니아빠", "네애미", "네엄마", "네에미", "느금", "느그엄마", "느그애미", "너네엄마", "너네애미", "너희엄마", "니미럴", "니기미", "니미랄", "니미씨", "네미랄",
			"애미뒤", "에미뒤", "애비뒤", "엄마뒤", "애미없", "애비없", "패드립",
			// 성적
			"섹스", "쎅스", "섹쓰", "쎅쓰", "색스", "보지년", "걸레년", "걸레같", "창녀", "창년", "창놈", "화냥년", "갈보", "빠구리", "떡치", "떡쳐", "보빨", "자빨", "딸딸이", "딸치", "딸쳐", "꼴려", "꼴리", "섹파", "변태새끼", "변태년",
			// 꺼져/죽어/닥쳐
			"닥쳐", "닥치고", "닥치라", "닥치세", "입닥", "아가리닥", "주둥이닥", "입털", "뒈져", "뒈지", "뒈질", "뒈짐", "뒤질래", "뒤져버", "디져", "디질", "디짐", "죽여버", "죽일놈", "죽일년", "죽어버려", "엿먹어", "엿이나", "엿같", "꺼지라", "꺼지세", "꺼져라", "꺼졍",
			"쳐죽", "처죽", "때려죽", "패죽",
			// 비하/혐오
			"한남충", "김치녀", "된장녀", "맘충", "급식충", "틀딱", "일베충", "메갈", "워마드", "김여사", "개독", "개슬람", "똥남아", "쪽바리", "쪽발이", "짱깨", "짱개", "짱꼴라", "깜둥이", "검둥이", "니그로", "왜놈", "빨갱이", "전라디언", "경상디언",
			"페미년", "좌좀", "좌빨", "찐따", "찌질이", "똥꼬", "똥구멍", "빡대가리", "돌대가리", "새대가리",
			// 기타 모욕/비속
			"시부엉", "씨부엉", "시부렁", "씨부렁", "씨부리", "쌍놈", "쌍년", "썅", "쌍뇬", "쌍넘", "개썅", "빡친", "빡쳐", "빡치", "엠창", "앰창", "엄창", "개박살", "너나잘"
	};

	/** 영어, 로마자 욕설(영문만 모은 모양으로 비교). */
	private static final String[] EN = {
			"fuck", "fuuck", "fvck", "shit", "shyt", "bitch", "biatch", "asshole", "arsehole", "bastard", "pussy", "cunt", "motherfuck", "slut", "whore", "killyourself", "nigger", "nigga", "faggot", "retard", "dickhead", "cocksucker", "blowjob", "handjob",
			"sibal", "ssibal", "sival", "ssival", "sibar", "ssibar", "sibbal", "xibal", "ssibbal", "tlqkf", "jiral", "jjiral", "byeongsin", "byungshin", "byungsin", "byeongshin", "jonna", "jotna", "jonnna", "gaesaekki", "gaesaeki", "gaesekki", "gesekki", "saekki", "sekki", "ssaekki", "ssekki", "michinnom", "michinnyeon", "ssipal", "ssipbal", "ssibalnom", "ssibalnyeon", "yeongmeogeo", "ddakchyeo", "dakchyeo", "kkeojyeo", "ggeojyeo", "dwijyeo", "dwaejyeo"
	};

	/** 짧아서 부분일치로 걸면 평범한 영어에 걸리는 영문 - 영문 낱말 전체가 이것일 때만. */
	private static final String[] EN_WHOLE_WORDS = {"sex", "cum", "porn", "fag", "wtf", "stfu", "kys", "mofo", "fck", "fuk", "siba", "ssiba", "michin", "nyeon", "jaji", "boji", "ssip"};

	/** 초성 욕설(따로 쓴 자모만 모은 모양으로 비교). 짧은 것이 긴 것을 품으므로(ㅅㅂ ⊃ ㅅㅂㄹㅁ) 핵심만. */
	private static final String[] CHO = {
			"ㅅㅂ", "ㅅㅃ", "ㅅㅍ", "ㅂㅅ", "ㅄ", "ㅈㄹ", "ㅈㄴ", "ㅁㅊ", "ㅅㄲ", "ㄲㅈ", "ㄷㅊ", "ㄴㄱㅁ", "ㄴㅇㅁ", "ㄴㅇㅂ", "ㅂㅈ", "ㄷㅅ", "ㅅㄹㄱ", "ㅈㄱㄹ"
	};

	/**
	 * 진짜 낱말이라 욕이 아닌 것(글자 풀기 모양에서 먼저 지운다). 짧은 욕설(시바, 닥쳐 …)이 들어간 평범한 말만.
	 */
	private static final String[] EXCEPT = {
			"시발점", "시발역", "시발지", "시발선", "시발자", "시발 택시", "시바견", "시바이누", "시바타", "시바스", "시바라", "시바사키", "시블링", "시바이", "시바람", "시바시",
			"닥쳐오", "닥쳐온", "닥쳐올", "닥쳐와", "닥쳐서", "닥쳤", "닥쳐있", "닥쳐가",
			"슈바이", "슈바르", "슈발리에", "슈벌리",
			"좇아", "좇는", "좇고", "좇아가", "쫓아",
			"호로록", "호로로"
	};

	private static final String[] EN_EXCEPT = {"shitake", "shitzu", "shittim", "mishit", "shiitake"};
	private static final Set<String> KO_N = new LinkedHashSet<>();
	private static final Set<String> KO_BARE = new LinkedHashSet<>();
	private static final Set<String> EXC_N = new LinkedHashSet<>();
	private static final Set<String> EN_L = new LinkedHashSet<>();
	private static final Set<String> EN_WHOLE = new LinkedHashSet<>();
	private static final Set<String> CHO_J = new LinkedHashSet<>();
	/** 한글 자판 영문으로 바꾼 한글 욕설(영문 5글자 이상만). */
	private static final Set<String> KEY_L = new LinkedHashSet<>();

	static {
		for (String w : KO) {
			String n = unpack(w);
			if (n.length() >= 2) {
				KO_N.add(n);
				if (bare(n).length() >= 3) {
					KO_BARE.add(bare(n));
				}
			}
			String k = keyboard(w);
			if (k.length() >= 5) {
				KEY_L.add(k);
			}
		}
		for (String w : EXCEPT) {
			String n = unpack(w);
			if (!n.isEmpty()) {
				EXC_N.add(n);
			}
		}
		for (String w : EN) {
			EN_L.add(latinOnly(w));
		}
		for (String w : EN_WHOLE_WORDS) {
			EN_WHOLE.add(w);
		}
		for (String w : CHO) {
			CHO_J.add(jamoOnly(w));
		}
	}

	private static boolean isLetter(char c) {
		return (c >= 0xAC00 && c <= 0xD7A3) || (c >= 0x3131 && c <= 0x3163) || (c >= 'a' && c <= 'z');
	}

	private static final class Tok {
		final String s;
		final boolean joinPrev;   // 앞 덩어리와 공백/점/줄표로만 떨어져 있음
		final boolean attached;   // 숫자가 바로 붙음
		Tok(String s, boolean joinPrev, boolean attached) {
			this.s = s;
			this.joinPrev = joinPrev;
			this.attached = attached;
		}
	}

	/**
	 * 글을 덩어리로 나눈다. 띄어쓰기/기호에서 끊고, 글자 사이에 낀 숫자는 무시한다("시1발"). 글자 앞뒤에 붙은 숫자("3개", "12시")는 끊는 것으로 본다.
	 * 한 글자짜리 덩어리가 둘 이상 이어지면(공백/점/줄표로만 떨어져 있을 때) 붙여서 본다("시 발", "병 신", "f u c k"). "개" 한 글자는 뒤 덩어리와 붙인다("개 새끼").
	 * 그 밖에는 안 붙인다("갈색 판"이 "색판", "시 바꿔주고"가 "시바꿔주고", "색: 판"이 되지 않게).
	 */
	private static List<String> pieces(String text) {
		String t = fold(text).toLowerCase(Locale.ROOT);
		List<Tok> toks = new ArrayList<>();
		StringBuilder cur = new StringBuilder();
		boolean sepOk = true, nextAttached = false, curAttached = false;
		for (int i = 0; i < t.length(); i++) {
			char c = t.charAt(i);
			if (isLetter(c)) {
				if (cur.length() == 0) {
					curAttached = nextAttached;
					nextAttached = false;
				}
				cur.append(c);
			} else if (c >= '0' && c <= '9') {
				int k = i;
				while (k < t.length() && t.charAt(k) >= '0' && t.charAt(k) <= '9') {
					k++;
				}
				boolean between = cur.length() > 0 && k < t.length() && isLetter(t.charAt(k));
				i = k - 1;
				if (!between) {
					if (cur.length() > 0) {
						toks.add(new Tok(cur.toString(), sepOk, true));
						cur.setLength(0);
						sepOk = false;
					}
					nextAttached = true;
					sepOk = false;
				}
			} else {
				if (cur.length() > 0) {
					toks.add(new Tok(cur.toString(), sepOk, curAttached));
					cur.setLength(0);
					sepOk = true;
				}
				if (!(c == ' ' || c == '\t' || c == '.' || c == '-' || c == '_' || c == '~' || c == '*')) {
					sepOk = false;
				}
			}
		}
		if (cur.length() > 0) {
			toks.add(new Tok(cur.toString(), sepOk, curAttached));
		}
		List<String> out = new ArrayList<>();
		int i = 0;
		while (i < toks.size()) {
			Tok tok = toks.get(i);
			StringBuilder acc = new StringBuilder(tok.s);
			int k = i + 1;
			if (tok.s.length() == 1 && !tok.attached) {
				while (k < toks.size() && toks.get(k).s.length() == 1 && toks.get(k).joinPrev && !toks.get(k).attached) {
					acc.append(toks.get(k).s);
					k++;
				}
				if (k == i + 1 && tok.s.equals("개") && k < toks.size() && toks.get(k).joinPrev && !toks.get(k).attached) {
					acc.append(toks.get(k).s);
					k++;
				}
			}
			i = k;
			out.add(acc.toString());
		}
		return out;
	}

	/** n 안에 w 가 있는지. 받침이 이어 붙은 글자("시바" 뒤에 ㅁ 받침 = "시밤")는 같은 낱말로 치지 않는다. */
	private static boolean has(String n, String w) {
		int from = 0;
		while (true) {
			int idx = n.indexOf(w, from);
			if (idx < 0) {
				return false;
			}
			if (idx > 0 && n.charAt(idx - 1) == '_' && w.charAt(0) != '_') {
				from = idx + 1;   // 앞 글자의 받침이지 새 글자의 첫 소리가 아님
				continue;
			}
			int end = idx + w.length();
			if (end >= n.length() || n.charAt(end) != '_' || w.charAt(w.length() - 1) == '_') {
				return true;
			}
			from = idx + 1;
		}
	}

	/** 욕설(초성 포함)이 들었으면 true. */
	public static boolean has(String text) {
		return find(text) != null;
	}

	/** 걸린 낱말(알아보기용 - 없으면 null). */
	public static String find(String text) {
		if (text == null || text.isBlank()) {
			return null;
		}
		List<String> ps = pieces(text);
		for (String p : ps) {
			String n = unpack(p);
			for (String e : EXC_N) {
				if (has(n, e)) {
					n = n.replace(e, "|");
				}
			}
			for (String w : KO_N) {
				if (has(n, w)) {
					return w;
				}
			}
			if (allJamo(p)) {
				String b = bare(n);
				for (String w : KO_BARE) {
					if (b.contains(w)) {
						return w;
					}
				}
			}
			String l = latinOnly(p);
			for (String e : EN_EXCEPT) {
				l = l.replace(e, "");
			}
			if (!l.isEmpty()) {
				for (String w : EN_L) {
					if (l.contains(w)) {
						return w;
					}
				}
				if (EN_WHOLE.contains(l)) {
					return l;
				}
				for (String w : KEY_L) {
					if (l.contains(w)) {
						return w;
					}
				}
			}
		}
		String j = jamoOnly(text);
		if (!j.isEmpty()) {
			for (String w : CHO_J) {
				if (j.contains(w)) {
					return w;
				}
			}
			if (j.equals("ㅗ")) {
				return "ㅗ";
			}
		}
		return null;
	}
}
