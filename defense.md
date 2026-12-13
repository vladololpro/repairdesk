# RepairDesk - разбор проекта для защиты

Документ для понимания кода, путей обработки запросов и тестов.  
Проект: Spring Boot REST-сервис мастерской по ремонту устройств.

## 0. Если читать перед парой

RepairDesk - это REST API, а не сайт с базой данных. Данные лежат в памяти, поэтому после перезапуска демо-заявки создаются заново.

Главная цепочка запроса:

```text
HTTP-запрос
  -> controller в web
  -> service в application
  -> интерфейс репозитория
  -> реализация репозитория в infrastructure
  -> доменная модель в domain
```

Если запомнить только пять вещей, то это:

| Вопрос | Ответ |
|---|---|
| Где правила статусов? | `domain/Ticket.java`, метод `canTransitionTo` |
| Где считается срок ремонта? | `Ticket.receive(...)` |
| Где подключается YAML? | `application.yml` + `SlaProperties`/`ReportProperties` |
| Где гарантируется атомарность? | `ConcurrentHashMap.computeIfPresent` в `InMemoryTicketRepository` |
| Где ошибки превращаются в HTTP? | `web/error/GlobalExceptionHandler.java` |

Одна заявка проходит путь:

```text
POST /tickets
  -> TicketController
  -> TicketService.create
  -> Ticket.receive
  -> TicketRepository.save
  -> 201 + Location
```

Смена статуса:

```text
PATCH /tickets/{id}/status
  -> TicketController
  -> TicketService.changeStatus
  -> проверки
  -> tickets.update
  -> Ticket.assignTo / complete / issue
  -> 200 или 409
```

CSV:

```text
POST /reports/workload/export
  -> ReportController
  -> WorkloadReportExporter
  -> WorkloadReportService
  -> WorkloadCsvRenderer
  -> ReportPublisher
  -> файл workload-report.csv
```

Если времени мало, читай в таком порядке:

1. этот раздел;
2. раздел 5.1-5.7 - пути запросов;
3. раздел 7 - что отвечать на защите;
4. раздел 9 - локальная правка;
5. раздел 10 - чек-лист требований.

## 1. Что умеет проект

- Создаёт заявки на ремонт.
- Назначает мастера.
- Ведёт статусы `RECEIVED -> IN_PROGRESS -> READY -> ISSUED`.
- Считает срок ремонта по приоритету `NORMAL`/`URGENT`.
- Показывает очередь с фильтрами и сортировкой.
- Считает загруженность и просроченные заявки.
- Выгружает отчёт в CSV.
- Имеет демо-страницу для ручной проверки.

Стек:

- Java 25 без preview;
- Spring Boot 4.2.0;
- Maven;
- JUnit Jupiter;
- Apache Commons CSV 1.14.1.

Выбранный модуль - CSV. PostgreSQL, Spring Security и HTTP-асинхронность не реализованы, потому что не выбирались.

## 2. Структура проекта

```text
src/main/java/repairdesk
├── RepairDeskApplication.java
├── domain
├── application
├── infrastructure
└── web

src/main/resources
├── application.yml
└── static/index.html
```

### Слои

```text
web -> application -> domain
infrastructure -> application -> domain
```

- `domain` - чистые правила предметной области.
- `application` - сценарии использования и интерфейсы репозиториев.
- `infrastructure` - Spring, хранение в памяти, CSV, конфигурация.
- `web` - REST-контроллеры, DTO, маппинг, обработка ошибок.

Зависимости направлены внутрь. `application` и `domain` не зависят от Spring, web или инфраструктуры.

Имена классов, методов и комментарии в Java-коде написаны на английском.

## 3. Порядок чтения кода

Рекомендуемый порядок, чтобы понять проект:

1. `README.md` - что умеет проект и как запускать.
2. `pom.xml` - версии Java, Spring Boot и зависимости.
3. `src/main/resources/application.yml` - SLA, каталог отчёта, демо-данные.
4. `domain/Ticket.java` - главная модель и правила переходов.
5. `application/TicketRepository.java`, `TechnicianRepository.java` - интерфейсы хранения.
6. `application/TicketService.java` - основной сценарий работы с заявкой.
7. `application/WorkloadReportService.java` - отчёт о загруженности.
8. `infrastructure/InMemoryTicketRepository.java` - атомарное обновление.
9. `web/TicketController.java`, `TicketMapper.java`, DTO - HTTP-слой.
10. `web/error/GlobalExceptionHandler.java` - ошибки в HTTP.
11. `infrastructure/csv/*` - CSV-модуль.
12. `src/test/java` - доказательства требований.

## 4. Основные файлы

### 4.1. `RepairDeskApplication.java`

Точка входа Spring Boot.

- `@SpringBootApplication` включает автоконфигурацию и сканирование компонентов.
- `@ConfigurationPropertiesScan` находит `SlaProperties` и `ReportProperties`.

### 4.2. `application.yml`

```yaml
repair:
  sla:
    normal: 48h
    urgent: 8h
  report:
    directory: ./reports
  demo:
    enabled: true
```

Здесь задаются:

- обычный и срочный SLA;
- каталог CSV-отчёта;
- включение демо-данных.

### 4.3. `domain/Ticket.java`

Главная доменная модель. Это `record`, то есть заявка неизменяемая: смена состояния создаёт новый объект.

Поля:

- `id`;
- `deviceName`;
- `issueDescription`;
- `priority`;
- `status`;
- `receivedAt`;
- `repairDeadline`;
- `technicianId`;
- `resolution`.

Заявка хранит дедлайн сразу при создании. `technicianId` появляется при назначении, `resolution` - при завершении ремонта. Удаления заявок нет, поэтому история доступна в любом статусе.

Ключевые методы:

- `receive(...)` - создаёт заявку, проверяет текст, ставит `RECEIVED`, берёт время из `Clock` и считает дедлайн;
- `assignTo(...)` - `RECEIVED -> IN_PROGRESS`;
- `complete(...)` - `IN_PROGRESS -> READY`;
- `issue()` - `READY -> ISSUED`;
- `canTransitionTo(...)` - единственное место с таблицей допустимых переходов;
- `isOverdue(now)` - просрочка только для `RECEIVED` и `IN_PROGRESS`, причём строго после дедлайна.

Важно: все методы перехода вызывают `requireTransitionTo(...)`, поэтому правило перехода не дублируется.

### 4.4. `domain/Technician.java`

Мастер: `id` и `name`. Имя не может быть пустым, пробелы обрезаются.

### 4.5. `application/TicketRepository.java`

Интерфейс хранения заявок:

- `save`;
- `findById`;
- `findAll`;
- `update`.

Интерфейс находится во внутреннем слое, реализация - во внешнем.

### 4.6. `application/TechnicianRepository.java`

Интерфейс хранения мастеров:

- `save`;
- `findById`;
- `findAll`.

Используется для проверки существования мастера при назначении и для `GET /technicians`.

### 4.7. `application/TicketService.java`

Главный прикладной сервис.

Методы:

- `create(...)` - вызывает `Ticket.receive(...)` и сохраняет заявку;
- `find(...)` - ищет заявку или бросает `TicketNotFoundException`;
- `search(...)` - фильтрует по статусу/приоритету и сортирует;
- `changeStatus(...)` - основной сценарий смены статуса.

Сортировка очереди:

1. `URGENT` перед `NORMAL`;
2. затем `receivedAt` от раннего к позднему;
3. затем `id` по возрастанию.

Порядок проверок в `changeStatus`:

1. валидация запроса;
2. наличие заявки;
3. допустимость перехода;
4. существование мастера, если нужен `IN_PROGRESS`;
5. атомарное обновление через репозиторий.

### 4.8. `application/WorkloadReportService.java`

Строит отчёт:

- `byStatus` - количество заявок по каждому из четырёх статусов, включая нули;
- `overdueCount` - количество просроченных заявок.

Агрегация по статусам сделана через Stream API и `Collectors.groupingBy` с `EnumMap`. Нулевые статусы добавляются через `putIfAbsent`.

Просрочка считается через `ticket.isOverdue(clock.instant())`.

### 4.9. `infrastructure/InMemoryTicketRepository.java`

Хранит заявки в `ConcurrentHashMap`.

Ключевой метод:

```java
public Optional<Ticket> update(UUID id, UnaryOperator<Ticket> change) {
    return Optional.ofNullable(tickets.computeIfPresent(id, (key, current) -> change.apply(current)));
}
```

`computeIfPresent` обеспечивает атомарное обновление: пока один поток меняет заявку, второй не вклинится между чтением и записью.

### 4.10. `infrastructure/config/AppConfig.java`

`@Configuration` создаёт бины:

- `Clock` (`Clock.systemUTC()`);
- `TicketService` с зависимостями из контейнера;
- `WorkloadReportService`;
- `TechnicianService`.

Сервисы получают зависимости через конструктор.

### 4.11. `infrastructure/config/SlaProperties.java`

`@ConfigurationProperties(prefix = "repair.sla")`. Поля имеют тип `Duration`.

Проверяет:

- `normal` задан;
- `urgent` задан;
- оба положительны;
- `urgent < normal`.

При ошибке приложение не стартует. Значения `normal` и `urgent` передаются в `TicketService` через `AppConfig`.

### 4.12. `infrastructure/config/ReportProperties.java`

`@ConfigurationProperties(prefix = "repair.report")`.

Проверяет, что каталог отчёта задан и не пустой.

### 4.13. `infrastructure/demo/DemoDataConfig.java`

`ApplicationRunner`, который выполняется после старта контекста.

Создаёт:

- мастеров `Петров Иван` и `Соколов Михаил`;
- 4 заявки в разных статусах;
- одну срочную заявку, доступную для назначения.

Демо можно отключить через `repair.demo.enabled=false`.

### 4.14. `web/TicketController.java`

REST-контроллер для заявок.

- `POST /tickets` - создаёт заявку, возвращает `201` и `Location`;
- `GET /tickets/{id}` - возвращает заявку;
- `GET /tickets` - возвращает список с фильтрами;
- `PATCH /tickets/{id}/status` - меняет статус.

Контроллер не содержит бизнес-логики: принимает DTO, вызывает сервис и маппит ответ.

### 4.15. `web/TicketMapper.java`

`@Component`, который преобразует `Ticket` в `TicketResponse`. Используется для создания, чтения и смены статуса, чтобы DTO был единым.

### 4.16. `web/TechnicianController.java`

`GET /technicians` возвращает список мастеров для назначения.

### 4.17. `web/ReportController.java`

- `GET /reports/workload` - отчёт о загруженности;
- `POST /reports/workload/export` - CSV-выгрузка.

Контроллер зависит от `ReportExporter` - прикладного интерфейса, а не от infrastructure-класса.

### 4.18. `web/error/GlobalExceptionHandler.java`

`@RestControllerAdvice` преобразует исключения в `ProblemDetail` с полем `code`.

Соответствие:

| Исключение | HTTP | code |
|---|---:|---|
| `TicketNotFoundException` | 404 | `TICKET_NOT_FOUND` |
| `TechnicianNotFoundException` | 404 | `TECHNICIAN_NOT_FOUND` |
| `InvalidTransitionException` | 409 | `INVALID_TRANSITION` |
| `InvalidRequestException`, `InvalidTicketDataException` | 400 | `INVALID_REQUEST` |
| `MethodArgumentNotValidException` | 400 | `INVALID_REQUEST` |
| `HttpMessageNotReadableException` | 400 | `INVALID_REQUEST` |
| `MethodArgumentTypeMismatchException` | 400 | `INVALID_REQUEST` |
| `ReportExportException` | 500 | `REPORT_EXPORT_FAILED` |

### 4.19. `infrastructure/csv/WorkloadReportExporter.java`

Реализует `ReportExporter`:

1. получает отчёт из `WorkloadReportService`;
2. рендерит CSV через `WorkloadCsvRenderer`;
3. публикует файл через `ReportPublisher`;
4. возвращает `PublishedReport`.

### 4.20. `infrastructure/csv/WorkloadCsvRenderer.java`

Пишет CSV в UTF-8:

```csv
status,count
RECEIVED,1
IN_PROGRESS,1
READY,1
ISSUED,1
OVERDUE,0
```

Порядок статусов задаётся через `TicketStatus.values()`, а не через порядок элементов во входной Map.

### 4.21. `infrastructure/csv/ReportPublisher.java`

Публикует CSV:

1. создаёт каталог;
2. пишет во временный файл;
3. делает `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)`;
4. если атомарное перемещение не поддерживается - бросает `ReportExportException`;
5. при ошибке удаляет временный файл, старый отчёт остаётся на месте.

## 5. Пути обработки запросов

### 5.1. Создание заявки

```text
POST /tickets
  -> TicketController.create(...)
  -> @Valid CreateTicketRequest
  -> TicketService.create(...)
  -> Clock.instant()
  -> Ticket.receive(...)
  -> TicketRepository.save(...)
  -> InMemoryTicketRepository.save(...)
  -> TicketMapper.toResponse(...)
  -> 201 + Location + DTO
```

Что важно объяснить:

- обязательные поля проверяет Bean Validation;
- приоритет по умолчанию `NORMAL`;
- время приёма берётся из `Clock`;
- дедлайн считается в `Ticket.receive`;
- `Location` формируется контроллером.

### 5.2. Получение заявки

```text
GET /tickets/{id}
  -> TicketController.get(...)
  -> TicketService.find(...)
  -> TicketRepository.findById(...)
  -> TicketNotFoundException, если нет
  -> TicketMapper.toResponse(...)
  -> 200 + DTO
```

### 5.3. Поиск и сортировка

```text
GET /tickets?status=...&priority=...
  -> TicketController.list(...)
  -> TicketService.search(...)
  -> TicketRepository.findAll()
  -> фильтры по status/priority
  -> сортировка QUEUE_ORDER
  -> TicketMapper.toResponse(...)
  -> 200 + список
```

### 5.4. Смена статуса

```text
PATCH /tickets/{id}/status
  -> TicketController.changeStatus(...)
  -> @Valid ChangeStatusRequest
  -> TicketService.changeStatus(...)
     1. validateStatusChangeRequest(...)
     2. find(id)
     3. ticket.canTransitionTo(target)
     4. technicians.findById(technicianId), если IN_PROGRESS
     5. tickets.update(id, current -> ...)
  -> InMemoryTicketRepository.update(...)
  -> current.assignTo(...) / complete(...) / issue()
  -> повторная проверка перехода в домене
  -> TicketMapper.toResponse(...)
  -> 200 + обновлённый DTO
```

Почему проверка перехода есть и в сервисе, и в домене:

- в сервисе - чтобы соблюсти порядок проверок и вернуть ошибку до поиска мастера;
- в домене - чтобы защитить инвариант при прямом вызове и при конкурентном изменении.

### 5.5. Назначение мастера и конкурентность

Два запроса одновременно пытаются назначить разных мастеров:

1. оба проходят валидацию;
2. оба находят заявку в `RECEIVED`;
3. оба видят, что переход в `IN_PROGRESS` допустим;
4. оба проверяют существование мастера;
5. оба вызывают `tickets.update(...)`;
6. `ConcurrentHashMap.computeIfPresent` сериализует обновления;
7. первый применяет `assignTo` и сохраняет мастера;
8. второй получает уже `IN_PROGRESS`, `requireTransitionTo` бросает `InvalidTransitionException`;
9. второй запрос возвращает `409 INVALID_TRANSITION`.

Итог: ровно один успех, сохраняется мастер победителя.

### 5.6. Загруженность

```text
GET /reports/workload
  -> ReportController.workload(...)
  -> WorkloadReportService.report(...)
  -> TicketRepository.findAll()
  -> Stream API: groupingBy status
  -> добавить нулевые статусы
  -> посчитать overdueCount
  -> WorkloadReportResponse
  -> 200 + JSON
```

### 5.7. CSV-выгрузка

```text
POST /reports/workload/export
  -> ReportController.export(...)
  -> ReportExporter.export()
  -> WorkloadReportExporter.export()
  -> WorkloadReportService.report()
  -> WorkloadCsvRenderer.render(...)
  -> ReportPublisher.publish(...)
  -> PublishedReport
  -> ExportReportResponse
  -> 200 + JSON с путём и временем публикации
```

CSV-модуль не требует отдельного локального сервиса или Maven-профиля.

### 5.8. Обработка ошибки

```text
Исключение
  -> GlobalExceptionHandler
  -> ProblemDetail
  -> HTTP status + code
```

Пример:

```json
{
  "detail": "Ticket ... cannot move from RECEIVED to ISSUED",
  "status": 409,
  "title": "Conflict",
  "code": "INVALID_TRANSITION"
}
```

### 5.9. Старт приложения

```text
RepairDeskApplication.main
  -> Spring Boot context
  -> @ConfigurationPropertiesScan
  -> SlaProperties / ReportProperties
  -> проверка конфигурации
  -> AppConfig: Clock + сервисы
  -> DemoDataConfig: мастера и заявки
  -> Tomcat на 8080
```

Если SLA некорректны, контекст падает до запуска сервера.

## 6. Тесты

Всего 40 тестов.

### 6.1. `domain/TicketTest.java`

Проверяет:

- нормальный дедлайн - 48 часов;
- срочный дедлайн - 8 часов;
- обязательные текстовые поля;
- просрочку ровно в срок и после него;
- просрочку только для активных статусов;
- полный жизненный цикл;
- запрещённые переходы;
- таблицу переходов.

### 6.2. `application/TicketServiceTest.java`

Проверяет:

- создание через `Clock` и настройки SLA;
- полный цикл через сервис;
- валидацию запроса до поиска заявки;
- проверку перехода до поиска мастера;
- `TechnicianNotFoundException`;
- сочетание фильтров;
- сортировку по приоритету, времени и id.

Использует `FakeTicketRepository` и `FakeTechnicianRepository`, без Spring.

### 6.3. `application/WorkloadReportServiceTest.java`

Проверяет:

- отчёт с нулевыми значениями;
- все четыре статуса;
- просрочку только для `RECEIVED`/`IN_PROGRESS`;
- правильный `overdueCount`.

Использует `FakeTicketRepository`, без Spring.

### 6.4. `web/TicketWebTest.java`

Проверяет HTTP-контракт:

- `201` и `Location`;
- `priority=NORMAL` по умолчанию;
- успешную смену статуса;
- `400` для битого JSON, пустого поля, неизвестного enum;
- `404` для неизвестной заявки и мастера;
- `409` для недопустимого перехода;
- поле `code` в `ProblemDetail`.

### 6.5. `web/TechnicianWebTest.java`

Проверяет `GET /technicians` и наличие мастера в списке.

### 6.6. `integration/RepairDeskIntegrationTest.java`

Проверяет:

- HTTP-путь контроллер -> сервис -> репозиторий;
- override `repair.sla.urgent=4h` без пересборки;
- обычный срок 48 часов;
- сохранение техника и решения после полного цикла.

### 6.7. `concurrency/ConcurrentAssignmentTest.java`

Проверяет:

- два одновременных назначения на разных мастеров;
- ровно один `200`;
- второй `409`;
- сохранение мастера победителя.

Использует `CountDownLatch` для одновременного старта и timeout на ожидание.

### 6.8. `infrastructure/csv/CsvReportModuleTest.java`

Проверяет:

- CSV создаётся;
- кодировка UTF-8;
- заголовок и строки статусов;
- ошибка обновления возвращает `500 REPORT_EXPORT_FAILED`;
- старый отчёт остаётся доступным.

### 6.9. `infrastructure/csv/ReportPublisherTest.java`

Проверяет:

- публикацию нового отчёта;
- замену старого отчёта;
- отсутствие временных файлов;
- сохранение старого отчёта при ошибке.

### 6.10. `infrastructure/csv/WorkloadCsvRendererTest.java`

Проверяет точный формат CSV:

- заголовок `status,count`;
- порядок статусов;
- строку `OVERDUE`.

### 6.11. `integration/InvalidSlaStartupTest.java`

Проверяет, что при некорректной комбинации SLA приложение не стартует.

### 6.12. `infrastructure/config/SlaPropertiesTest.java`

Проверяет:

- привязку `48h/8h`;
- отсутствие обязательного значения;
- `urgent < normal`;
- положительные длительности.

### 6.13. Вспомогательные тестовые файлы

- `support/ApiClient.java` - HTTP-клиент для интеграционных тестов;
- `support/FakeTicketRepository.java` - тестовый репозиторий без Spring.

## 7. Что отвечать на защите

### 7.1. Короткое объяснение проекта

RepairDesk - Spring Boot REST-сервис мастерской. Заявка создаётся с приоритетом и сроком, назначается мастер, проходит статусы, выдаётся клиенту. Отдельно считаются загруженность и просрочка, есть CSV-выгрузка. Архитектура разделена на domain/application/infrastructure/web.

### 7.2. Путь запроса

Любой запрос идёт так:

```text
HTTP -> Controller -> Service -> Repository -> Domain
```

Ответ идёт обратно через DTO и маппер. Ошибки централизованно преобразуются в `ProblemDetail`.

### 7.3. Где что находится

| Вопрос | Ответ |
|---|---|
| Где правила переходов? | `Ticket.canTransitionTo` и `requireTransitionTo` |
| Где считается дедлайн? | `Ticket.receive` |
| Где берётся время? | `Clock` из `AppConfig` |
| Где проверяется SLA? | `SlaProperties` при старте |
| Где настраивается YAML? | `application.yml` + `@ConfigurationProperties` |
| Где атомарность назначения? | `ConcurrentHashMap.computeIfPresent` + повторная проверка в домене |
| Где обработка ошибок? | `GlobalExceptionHandler` |
| Где CSV? | `infrastructure/csv` |
| Где интерфейс репозитория? | `application/*Repository` |
| Где реализация хранения? | `infrastructure/InMemory*Repository` |

### 7.4. Частые вопросы

**Почему `record`?**

Заявка неизменяемая: смена статуса создаёт новый объект, поэтому состояние нельзя случайно изменить.

**Почему `Clock`?**

Чтобы тестировать дедлайны и просрочку с фиксированным временем.

**Почему интерфейсы репозиториев в `application`?**

Чтобы прикладной слой не зависел от инфраструктуры и мог тестироваться с fake-репозиторием.

**Почему `ReportExporter`?**

Чтобы web-контроллер не зависел от CSV-классов из infrastructure.

**Почему `computeIfPresent`?**

Это атомарная операция `ConcurrentHashMap`: проверка и обновление заявки происходят под одной блокировкой.

**Почему проверка перехода есть в сервисе и домене?**

Сервис обеспечивает порядок проверок и понятную ошибку до поиска мастера. Домен защищает инвариант при прямом вызове и при конкурентном изменении.

**Почему старый CSV не теряется?**

Сначала пишется временный файл. Только после успешной записи он атомарно заменяет целевой файл. При ошибке старый файл не трогается.

**Почему нет базы данных?**

В выбранном варианте базовой части достаточно хранения в памяти. PostgreSQL - отдельный модуль, который не выбирался. Из-за этого данные сбрасываются при перезапуске.

## 8. Быстрая проверка

```bash
mvn clean verify
mvn spring-boot:run
```

Открыть:

```text
http://localhost:8080
```

Минимальный сценарий:

1. создать заявку;
2. назначить мастера;
3. перевести в `READY`;
4. выдать;
5. создать новую заявку и сразу нажать «Выдать» - получить `409`;
6. открыть загруженность;
7. выгрузить CSV.

## 9. Локальная правка на 5-10 минут

На защите преподаватель может попросить небольшую правку. Главное - не паниковать и идти по шагам.

### 9.1. Порядок действий

1. Понять, к какому слою относится правка:
   - правило статуса или срока - `domain`;
   - сценарий - `application`;
   - HTTP-параметр или ответ - `web`;
   - хранение, CSV, конфигурация - `infrastructure`.
2. Найти класс через поиск по имени.
3. Сделать минимальную правку, не переписывать полпроекта.
4. Обновить или добавить тест.
5. Запустить точечный тест:

```bash
mvn -Dtest=НужныйТест test
```

6. В конце прогнать:

```bash
mvn clean verify
```

7. Объяснить diff: что изменено, в каком слое и какой тест это проверяет.

### 9.2. Примеры возможных правок

**Изменить обычный SLA**

- файл: `src/main/resources/application.yml`;
- поле: `repair.sla.normal`;
- тесты: `SlaPropertiesTest`, при необходимости `RepairDeskIntegrationTest`.

**Изменить порядок сортировки**

- файл: `application/TicketService.java`;
- поле: `QUEUE_ORDER`;
- тест: `TicketServiceTest.searchCombinesFiltersAndSortsByPriorityThenReceiveTime`.

**Добавить фильтр по мастеру**

- `web/TicketController.java` - добавить параметр;
- `application/TicketService.java` - добавить фильтр в `search`;
- `application/TicketRepository.java` - обычно менять не нужно, фильтрация идёт по `findAll`;
- тест: `TicketServiceTest` и при необходимости `TicketWebTest`.

**Изменить имя CSV-файла**

- файл: `infrastructure/csv/WorkloadReportExporter.java`;
- константа: `FILE_NAME`;
- тест: `CsvReportModuleTest`.

**Изменить текст ошибки**

- файл: `domain/Ticket.java` или `application/TicketService.java`;
- тесты: `TicketTest`, `TicketServiceTest`, `TicketWebTest`.

**Добавить новое поле в ответ**

- `domain/Ticket.java` - если поле нужно в модели;
- `web/dto/TicketResponse.java`;
- `web/TicketMapper.java`;
- тесты: `TicketWebTest`, `RepairDeskIntegrationTest`.

### 9.3. Что говорить про свою правку

Шаблон ответа:

```text
Я изменил <что> в <слое>, потому что <зачем>.
Основная логика находится в <класс>.
Проверка: <тест> и/или <HTTP-запрос>.
Результат: <200/201/400/409>, тесты проходят.
```

## 10. Чек-лист соответствия заданию

| Требование | Где реализовано | Чем подтверждается |
|---|---|---|
| JDK 25, Maven, Spring Boot 4.x, версия зафиксирована | `pom.xml` | `mvn clean verify` |
| Назначение зависимостей объяснено | `README.md`, `pom.xml` | review |
| Модель заявки содержит все поля | `domain/Ticket.java` | `TicketTest` |
| Демо: 2 мастера и минимум 3 заявки | `DemoDataConfig` | запуск, `/tickets`, `/technicians` |
| Приём: обязательные поля, `NORMAL` по умолчанию, `Clock`, дедлайн | `Ticket.receive`, `TicketService.create` | `TicketTest`, `TicketServiceTest` |
| Назначение: существующий мастер, атомарность, ровно один успех | `TicketService`, `InMemoryTicketRepository`, `Ticket.assignTo` | `ConcurrentAssignmentTest` |
| Завершение: непустой `resolution`, мастер сохраняется | `Ticket.complete` | `TicketTest`, `TicketServiceTest` |
| Выдача: только после `READY`, история доступна | `Ticket.issue`, `GET /tickets/{id}` | `TicketTest`, `TicketWebTest` |
| Запрещённые переходы дают ошибку | `Ticket.canTransitionTo` | `TicketTest`, `TicketWebTest` |
| Просрочка строго после дедлайна, только активные статусы | `Ticket.isOverdue` | `TicketTest`, `WorkloadReportServiceTest` |
| Используются `Instant` и `Duration` | `Ticket`, `TicketService`, `SlaProperties` | review, тесты |
| `POST /tickets`: 201, DTO, `Location` | `TicketController` | `TicketWebTest` |
| `GET /tickets/{id}`: 200 и все поля | `TicketController`, `TicketMapper`, `TicketResponse` | `TicketWebTest`, `RepairDeskIntegrationTest` |
| `GET /tickets`: фильтры и сортировка | `TicketService.search` | `TicketServiceTest` |
| `PATCH /tickets/{id}/status`: условные поля, 200 | `TicketService.changeStatus` | `TicketWebTest` |
| `GET /reports/workload`: все статусы, нули, overdue, Stream API | `WorkloadReportService` | `WorkloadReportServiceTest` |
| Ошибки в `ProblemDetail` с полем `code` | `GlobalExceptionHandler` | `TicketWebTest` |
| Порядок проверок при смене статуса | `TicketService.changeStatus` | `TicketServiceTest` |
| `@RestController` и валидация DTO | `web/*Controller` | web-тесты |
| `@RestControllerAdvice` для ошибок | `GlobalExceptionHandler` | web-тесты |
| `@Component` для маппинга заявки | `TicketMapper` | используется всеми сценариями |
| Сервисы тестируются без Spring | `TicketServiceTest`, `WorkloadReportServiceTest` | `mvn test` |
| Интерфейсы репозиториев внутри, реализации снаружи | `application/*Repository`, `infrastructure/InMemory*Repository` | review |
| `@Configuration` с `Clock` и сервисами | `AppConfig` | контекстные тесты |
| YAML `48h/8h`, `Duration`, проверка при старте | `application.yml`, `SlaProperties` | `SlaPropertiesTest`, `InvalidSlaStartupTest` |
| Значения SLA передаются в сервис из конфигурации | `AppConfig.ticketService` | `RepairDeskIntegrationTest` |
| Зависимости направлены внутрь | структура пакетов | review |
| Правила переходов и расчёт срока в одном месте | `Ticket` | review |
| Имена и комментарии в коде на английском | Java-файлы | review |
| Override `urgent=4h` без пересборки | `application.yml`, `README.md` | `RepairDeskIntegrationTest` |
| Некорректный SLA останавливает запуск | `SlaProperties` | `InvalidSlaStartupTest` |
| CSV: UTF-8, заголовок, порядок статусов | `WorkloadCsvRenderer` | `WorkloadCsvRendererTest` |
| CSV: каталог из YAML | `ReportProperties`, `application.yml` | `CsvReportModuleTest` |
| CSV: временный файл и атомарное перемещение | `ReportPublisher` | `ReportPublisherTest` |
| CSV: ошибка публикации и сохранение старого отчёта | `ReportPublisher` | `CsvReportModuleTest`, `ReportPublisherTest` |
| Unit: фиксированный `Clock`, оба срока, просрочка | `TicketTest` | `mvn test` |
| Web: 201/`Location`, смена статуса, 400/404/409 с `code` | `TicketWebTest` | `mvn test` |
| Integration: HTTP-путь, override YAML, отказ запуска | `RepairDeskIntegrationTest`, `InvalidSlaStartupTest` | `mvn test` |
| Concurrent: синхронный старт, timeout, ровно один успех | `ConcurrentAssignmentTest` | `mvn test` |
| Выбранный CSV-модуль: успех и отказ | `CsvReportModuleTest`, `ReportPublisherTest` | `mvn test` |
| README: сборка, запуск, тесты, демо, HTTP-цепочка, отказ, override, модуль | `README.md` | review |
