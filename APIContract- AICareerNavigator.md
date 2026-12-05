# AI Career Navigator · HTTP API

Локальный адрес по умолчанию `http://localhost:4567`. Сервер принимает и возвращает JSON. Для всех маршрутов, кроме `GET /health`, регистрации, входа и CORS preflight, передавайте `Authorization: Bearer <token>`. JWT действует один час. При 401 фронтенд возвращает пользователя на экран входа. Для выхода удалите токен на клиенте.

## Аккаунт, цель и каталог

| Метод и путь | Запрос | Результат |
|---|---|---|
| POST /auth/register | `{"name":"Аня","email":"anna@example.org","password":"password1","passwordConfirmation":"password1"}` | 201, при занятом email 409 |
| POST /auth/login | email, password | 200, поля `token` и `message`. Неверные данные дают 401 |
| GET /profile | — | name, email, grade, targetRoleId, targetRoleName, targetRole |
| PUT /profile | Любая комбинация name, grade и targetRoleId. Например `{"grade":"Junior","targetRoleId":1}`. Значение null снимает цель | 200. Грейды Student, Junior, Middle, Senior |
| GET /roles | Необязательный фильтр category | `{"roles":[…]}` |
| GET /roles/:id | — | Роль и массив skills с id, name, requiredLevel |
| GET /skills | — | `{"skills":[…]}` |
| GET /skills/catalog | — | Навыки с синонимами |
| GET /skills/normalize?q=SQL | — | Канонический навык или 404 |
| GET /skills/graph | — | nodes и edges. Связь from → to ведёт от предпосылки к зависимому навыку |
| PUT /skills/assessment | `{"skillId":3,"level":2}` | 200, повторное сохранение обновляет оценку. Шкала 1–5 |
| GET /skills/assessment | — | `{"assessments":[…]}` для текущего пользователя |
| GET /match?roleId=1 | — | roleId, matchPercentage, missingSkills |

## Карта, материалы и план

* `GET /plan` возвращает цель (roleId, role), текущий процент readiness, mastered, remainingSteps и массив steps в порядке приоритета. Шаг содержит skillId, name, requiredLevel, currentLevel, selfLevel, confirmedLevel, gap, demand (доля 0–1), gainPercent (процентные пункты), topics, materials и status (mastered, learning, next или later). Для карты сгруппируйте next и later как «предстоит». До выбора цели сервер возвращает 400.
* afterThreeSteps показывает готовность после освоения трёх первых незакрытых шагов. materialMinutes — суммарное время материалов оставшихся шагов, estimatedWeeks — ориентир по этому объёму при weeklyHours часах в неделю.
* `GET /learning/skills/:id` возвращает skill, categories, topics, materials и progress. Для навыка вне текущей роли progress равен null. Для навыка роли есть gainPercent.
* `GET /materials` принимает необязательные skillId, q и format, возвращает `{"materials":[…]}`. Поиск охватывает название материала, навык и тему. Форматы: documentation, course, article, book, video, practice. У материала есть id, skillId, skill, title, url, format и minutes.
* `GET /dashboard` возвращает план, profile и market целевой роли. Короткий совет запрашивается отдельно через `GET /recommendation` (поле advice), чтобы основной экран открывался и при недоступности модели.

## Тестирование навыка

1. `POST /tests` с `{"skillId":3}` запускает базовый тест по справочнику. Для вопросов от модели отправьте `POST /tests/generate` с `{"skillId":3,"difficulty":"medium"}`. Поддерживаются easy, medium и hard.
2. Ответ 201 содержит attemptId и массив questions. В каждом элементе есть prompt и четыре строки options. Фронтенд хранит выбор при переходе между вопросами.
3. `POST /tests/:id/submit` принимает `{"answers":[1,0]}`: один индекс 0–3 на каждый вопрос, в исходном порядке. Ответ содержит correct, total, passed, confirmedLevel. Проходной порог 70%, уровни для сложностей 2, 3, 5 соответственно. Для неуспешной попытки confirmedLevel равен 0. Повторная отправка возвращает сохранённый результат. Для пересдачи создайте новую попытку.
4. После отправки обновите /match и /plan. В зачёт идёт лучший успешный тест. При наличии самооценки засчитывается меньшее из самооценки и результата. Чужая попытка возвращает 404.

## Рынок

| Маршрут | Данные |
|---|---|
| GET /roles/:id/stats | roleId, vacancyCount, salaryMedian, currency и skills с count и share. Медиана может быть null |
| GET /roles/:id/history | roleId, roleName и snapshots по датам |
| GET /roles/:id/vacancies | roleId и vacancies из последнего сбора. Для каждой вакансии id, title, employer, salaryFrom, salaryTo, currency, url. Если выбранная роль существует и вакансий нет, вернётся пустой массив |

`url` содержит адрес объявления из `vac_url` API «Работа России». У сохранённых вакансий без адреса поле равно `null`. Для существующей базы перед обновлением API примени `sql/07-vacancy-url.sql`. При следующих сборах ссылки будут сохраняться вместе с вакансиями.
| GET /market/compare | roles с id, name, readiness, snapshotDate, vacancyCount, salaryMedian, salaryGrowth, vacancyGrowth и topSkills. Выберите нужные строки на клиенте |
| GET /sync/status | Состояние фонового обновления |
| POST /sync/run | 202 при запуске фонового обновления, 200 если оно уже идёт |

Рост измеряется в процентах. Без подходящего исторического снимка рост равен null. Возвращайте на экран «нет данных» для null. Значение 0 означает измеренный ноль.

## Подключение модели

Сокомандник реализует интерфейс `org.career.navigator.integration.LearningAssistant` и указывает полное имя класса в файле `src/main/resources/META-INF/services/org.career.navigator.integration.LearningAssistant`. Метод questions получает название навыка и сложность, возвращает список QuizQuestion (prompt, четыре уникальных options, правильный индекс answer). Метод advice получает ближайшие навыки из плана. Ключи и настройка провайдера остаются на сервере. До подключения реализации оба вызова модели возвращают HTTP 503. Проверку ответов и хранение попыток выполняет бэкенд.

## Дополнительный карьерный профиль

`PUT /profile/career` сохраняет resume, currentRole, experienceYears, skills (строка) и desiredSalary. Числа неотрицательные. `GET /profile/career` возвращает эти поля и название целевой роли из основного профиля, а до первого сохранения — 404. Обе операции используют пользователя из JWT.
