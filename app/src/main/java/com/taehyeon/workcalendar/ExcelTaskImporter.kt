package com.taehyeon.workcalendar

import android.content.Context
import java.io.InputStream

/**
 * 데일리태스크 엑셀(.xlsx) 가져오기 인터페이스.
 *
 * 앱의 업로드 버튼(ActivityResultContracts.OpenDocument), 공유 시트(ACTION_SEND / ACTION_VIEW),
 * 링크 가져오기에서 `.xlsx` 데이터를 고르면 이 인터페이스의 구현체로 넘깁니다.
 * 돌려주는 [XlsxTaskParser.WorkbookParse]의 `days`(Map<"yyyy-MM-dd", DayInfo>)를
 * WorkDataRepository.importExcelDays()가 기존 날짜의 사용자 수정(userEdited · 특근 · 연차 · 병가 · original)은
 * 보존한 채 tasks/coworkers(및 일반 날짜의 구분·시간)만 병합합니다.
 *
 * v1.3.4: 결과에 `matchedName`(엑셀에서 찾은 내 행 이름, 없으면 null)과 `candidateNames`(엑셀 명단)가
 * 함께 들어 있어, 설정의 '내 이름'이 비어 있거나 엑셀 명단과 다를 때 화면에서 본인 이름을 골라
 * 설정에 저장한 뒤 곧바로 다시 반영할 수 있습니다.
 */
interface ExcelTaskImporter {
    val displayName: String

    @Throws(Exception::class)
    fun import(context: Context, input: InputStream): XlsxTaskParser.WorkbookParse
}

/**
 * 순수 Kotlin 경량 `.xlsx` 파서 구현체.
 * 외부 라이브러리(Apache POI 등) 없이 `java.util.zip` + `org.xmlpull.v1.XmlPullParser`만 사용합니다.
 */
class XlsxTaskImporter : ExcelTaskImporter {
    override val displayName: String = "순수 Kotlin .xlsx 파서"

    override fun import(context: Context, input: InputStream): XlsxTaskParser.WorkbookParse {
        return XlsxTaskParser.parseWorkbook(input, UserPrefs.get(context).myName)
    }
}
