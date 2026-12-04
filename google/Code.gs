/**
 * 꿈돌이 퇴근 알리미 — 구글시트 공유 서버 (Google Apps Script)
 *
 * 이 코드를 구글시트의 [확장 프로그램 → Apps Script]에 붙여 넣고 웹 앱으로 배포하면
 * 웹 버전과 안드로이드 앱이 같은 캐릭터 목록을 함께 쓸 수 있어요.
 *  - 시트 'chars' 탭: 캐릭터 목록(이름, 종류, 배경 제거 설정 등)
 *  - 구글 드라이브 폴더 '몽실별펫_이미지': 캐릭터 그림(사진) 파일
 * 주소를 아는 사람은 누구나 캐릭터를 추가·수정·삭제할 수 있어요.
 */

var SHEET = 'chars';
var HEAD = ['id', 'kind', 'name', 'removeBg', 'strength', 'imgRev', 'rev'];
var MAX_IMG = 3000000; // 이미지 한 장 최대 글자 수(약 2.2MB)

function sheet_() {
  var ss = SpreadsheetApp.getActiveSpreadsheet();
  var s = ss.getSheetByName(SHEET);
  if (!s) {
    s = ss.insertSheet(SHEET);
    s.appendRow(HEAD);
  }
  return s;
}

function folder_() {
  var p = PropertiesService.getScriptProperties();
  var id = p.getProperty('folderId');
  if (id) {
    try { return DriveApp.getFolderById(id); } catch (e) {}
  }
  var f = DriveApp.createFolder('몽실별펫_이미지');
  p.setProperty('folderId', f.getId());
  return f;
}

function rows_() {
  var s = sheet_();
  var n = s.getLastRow();
  if (n < 2) return [];
  return s.getRange(2, 1, n - 1, HEAD.length).getValues().map(function (r) {
    return {
      id: String(r[0]),
      kind: String(r[1]),
      name: String(r[2]),
      removeBg: r[3] === true || r[3] === 'TRUE' || r[3] === 1,
      strength: Number(r[4]) || 35,
      imgRev: Number(r[5]) || 0,
      rev: Number(r[6]) || 0
    };
  });
}

function rowIndex_(id) {
  var s = sheet_();
  var n = s.getLastRow();
  if (n < 2) return -1;
  var ids = s.getRange(2, 1, n - 1, 1).getValues();
  for (var i = 0; i < ids.length; i++) if (String(ids[i][0]) === id) return i + 2;
  return -1;
}

function file_(name) {
  var it = folder_().getFilesByName(name);
  return it.hasNext() ? it.next() : null;
}

function json_(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}

function okId_(id) { return /^[A-Za-z0-9_-]{1,40}$/.test(String(id || '')); }
function okKind_(k) { return k === 'cloud' || k === 'star' || k === 'custom'; }

/** 읽기: ?action=list  /  ?action=img&id=...&kind=out|orig */
function doGet(e) {
  var a = (e && e.parameter && e.parameter.action) || 'list';
  if (a === 'list') {
    return json_({
      ok: true,
      seeded: PropertiesService.getScriptProperties().getProperty('seeded') === '1',
      chars: rows_(),
      now: Date.now()
    });
  }
  if (a === 'img') {
    var id = e.parameter.id, kind = e.parameter.kind === 'orig' ? 'orig' : 'out';
    if (!okId_(id)) return json_({ ok: false, error: 'bad id' });
    var f = file_(id + '_' + kind);
    return json_({ ok: !!f, data: f ? f.getBlob().getDataAsString() : null });
  }
  return json_({ ok: false, error: 'unknown action' });
}

/** 쓰기: 본문은 JSON 글자 {action: upsert | remove | putImg, ...} */
function doPost(e) {
  var lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    var b = JSON.parse(e.postData.contents);
    var a = b.action;
    var s = sheet_();

    if (a === 'upsert') {
      var c = b.char || {};
      if (!okId_(c.id) || !okKind_(c.kind)) return json_({ ok: false, error: 'bad char' });
      var name = String(c.name || '캐릭터').slice(0, 12);
      var strength = Math.min(100, Math.max(1, Number(c.strength) || 35));
      var idx = rowIndex_(c.id);
      var now = Date.now();
      if (idx < 0) {
        s.appendRow([c.id, c.kind, name, c.removeBg !== false, strength, 0, now]);
      } else {
        var imgRev = s.getRange(idx, 6).getValue();
        s.getRange(idx, 1, 1, HEAD.length).setValues([[c.id, c.kind, name, c.removeBg !== false, strength, imgRev, now]]);
      }
      PropertiesService.getScriptProperties().setProperty('seeded', '1');
      return json_({ ok: true });
    }

    if (a === 'remove') {
      if (!okId_(b.id)) return json_({ ok: false, error: 'bad id' });
      var ri = rowIndex_(b.id);
      if (ri > 0) s.deleteRow(ri);
      ['out', 'orig'].forEach(function (k) {
        var f = file_(b.id + '_' + k);
        if (f) f.setTrashed(true);
      });
      PropertiesService.getScriptProperties().setProperty('seeded', '1');
      return json_({ ok: true });
    }

    if (a === 'putImg') {
      if (!okId_(b.id)) return json_({ ok: false, error: 'bad id' });
      var kind = b.kind === 'orig' ? 'orig' : 'out';
      var data = String(b.data || '');
      if (data.indexOf('data:image/') !== 0 || data.length > MAX_IMG) return json_({ ok: false, error: 'bad image' });
      var name2 = b.id + '_' + kind;
      var f2 = file_(name2);
      if (f2) f2.setContent(data);
      else folder_().createFile(name2, data, MimeType.PLAIN_TEXT);
      var rev = 0;
      if (kind === 'out') {
        var pi = rowIndex_(b.id);
        if (pi > 0) {
          rev = Date.now();
          s.getRange(pi, 6).setValue(rev);
        }
      }
      return json_({ ok: true, imgRev: rev });
    }

    return json_({ ok: false, error: 'unknown action' });
  } catch (err) {
    return json_({ ok: false, error: String(err) });
  } finally {
    lock.releaseLock();
  }
}
