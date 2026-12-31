package com.zenkit.comics.domain.source

/**
 * 仅作格式演示的示例图源模板。
 * 地址全部使用占位域名 example.org，不指向任何真实站点，也不包含任何真实内容；
 * 应用不会自动导入它，需要用户手动「用模板新建」并自行改成自己有权访问的图源。
 */
object SourceDemo {
    const val TEMPLATE_NAME = "示例模板（仅演示格式）"

    val TEMPLATE_JSON: String = """
        {
          "format": 1,
          "id": "demo.example",
          "name": "示例模板（仅演示格式）",
          "version": "1.0.0",
          "description": "仅演示图源规则格式：地址为占位域名 example.org，不指向真实站点、不内置任何内容。请自行导入你有权访问的图源规则。",
          "baseUrl": "https://example.org",
          "charset": "UTF-8",
          "referer": "{base}/",
          "headers": {
            "User-Agent": "Mozilla/5.0 (Linux; Android) ZenKitComics"
          },
          "search": {
            "url": "{base}/search?q={keyword}&page={page}",
            "method": "GET",
            "items": {
              "regex": "<a class=\"comic\" href=\"([^\"]+)\" title=\"([^\"]+)\" data-cover=\"([^\"]+)\">",
              "url": 1,
              "title": 2,
              "cover": 3,
              "limit": 50
            },
            "maxResults": 50
          },
          "detail": {
            "url": "{url}",
            "titleRegex": "<h1>([^<]+)</h1>",
            "authorRegex": "作者[:：]\\s*([^<]+)",
            "coverRegex": "<img class=\"cover\" src=\"([^\"]+)\"",
            "descriptionRegex": "<div class=\"desc\">([\\s\\S]*?)</div>",
            "tagsRegex": "<span class=\"tag\">([^<]+)</span>"
          },
          "chapters": {
            "list": {
              "regex": "<li class=\"chapter\"><a href=\"([^\"]+)\">([^<]+)</a></li>",
              "url": 1,
              "title": 2,
              "reverse": false
            }
          },
          "pages": {
            "images": "<img[^>]+data-src=\"([^\"]+)\"",
            "urlTemplate": "{base}{value}",
            "split": "[,|]",
            "downloadHeaders": {
              "Accept": "image/*"
            },
            "downloadReferer": "chapter",
            "pagination": {
              "nextRegex": "<a class=\"next\" href=\"([^\"]+)\"",
              "maxPages": 10
            },
            "maxImages": 300
          }
        }
    """.trimIndent()
}
