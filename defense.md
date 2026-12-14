# RepairDesk - подробный разбор проекта для защиты

Этот файл рассчитан на чтение с телефона перед парой.
Задача: понять, как устроен проект, что где лежит, как проходит запрос и что отвечать на вопросы.

Проект: Spring Boot REST-сервис мастерской по ремонту устройств.
Стек: Java 25, Spring Boot 4.2.0, Maven, JUnit Jupiter, Apache Commons CSV.

Выбранный модуль: CSV.
PostgreSQL, Spring Security и HTTP-асинхронность не реализованы, потому что не выбирались.

Если времени мало, читай в таком порядке:

1. раздел 0 - главное за минуту;
2. разделы 4.1-4.7 - пути запросов;
3. раздел 8.3-8.4 - где что искать и частые вопросы;
4. раздел 11 - мини-шпаргалка.

---

## 0. Самое главное за 1 минуту

### Что это за проект

Это REST API, а не сайт с базой данных.

Данные хранятся в памяти:

- после перезапуска данные сбрасываются;
- при старте заново создаются демо-мастера и демо-заявки;
- отдельная БД не нужна.

### Главная цепочка запроса

```text
HTTP-запрос
  -> Controller (web)
  -> Service (application)
  -> Repository interface (application)
  -> Repository implementation (infrastructure)
  -> Domain model (domain)
```

Ответ идёт обратно:

```text
domain -> service -> mapper/DTO -> controller -> HTTP
```

### Пять вещей, которые надо запомнить

| Вопрос | Ответ |
|---|---|
| Где правила статусов? | `domain/Ticket.java`, метод `canTransitionTo` |
| Где считается срок ремонта? | `Ticket.receive(...)` |
| Где YAML? | `application.yml` + `SlaProperties` / `ReportProperties` |
| Где атомарность? | `ConcurrentHashMap.computeIfPresent` (атомарное обновление записи) |
| Где ошибки превращаются в HTTP? | `GlobalExceptionHandler` (централизованная обработка ошибок) |

### Короткий словарь терминов

- SLA - нормативный срок ремонта.
- `resolution` - описание выполненных работ.
- `byStatus` - количество заявок по каждому статусу.
- `overdueCount` - количество просроченных заявок.
- нулевые статусы - статусы без заявок, которые выводятся со значением `0`.
- `Clock` - источник текущего времени, который можно зафиксировать в тестах.
- DTO - объект для передачи данных по HTTP.
- `ProblemDetail` - стандартный формат ошибок Spring.
- `computeIfPresent` - атомарная операция обновления записи в `Map`.
- `Instant` - конкретный момент времени.
- `Duration` - длительность, например 48 часов.
- `ConcurrentHashMap` - потокобезопасная Map для хранения данных.
- `EnumMap` - Map, где ключами являются значения enum.

### Если спросят: «Покажи путь запроса»

Для создания заявки:

```text
POST /tickets
  -> TicketController.create
  -> TicketService.create
  -> Ticket.receive
  -> TicketRepository.save
  -> InMemoryTicketRepository.save
  -> TicketMapper.toResponse
  -> 201 + Location
```

Для смены статуса:

```text
PATCH /tickets/{id}/status
  -> TicketController.changeStatus
  -> TicketService.changeStatus
  -> проверка запроса
  -> поиск заявки
  -> проверка перехода
  -> проверка мастера
  -> tickets.update
  -> Ticket.assignTo / complete / issue
  -> 200 или 409
```

---

## 1. Ответы по условию задания

Ниже - требования задания и места, где они реализованы.

### 1.1. Модель и правила мастерской

| Требование | Где реализовано |
|---|---|
| Заявка: id, устройство, неисправность, приоритет, статус, время приёма, срок | `domain/Ticket.java` |
| Приоритет `NORMAL`/`URGENT` | `TicketPriority` |
| Статусы `RECEIVED`, `IN_PROGRESS`, `READY`, `ISSUED` | `TicketStatus` |
| `technicianId` появляется при назначении | `Ticket.assignTo` |
| `resolution` (описание выполненных работ) появляется при завершении | `Ticket.complete` |
| Название и описание обязательны | `Ticket.receive`, `CreateTicketRequest` |
| По умолчанию `NORMAL` | `Ticket.receive` |
| Время приёма из `Clock` (источник текущего времени) | `TicketService.create` |
| Срок считается при создании и сохраняется | `Ticket.receive` |
| Назначение только существующего мастера | `TicketService.changeStatus` |
| Одновременное назначение: ровно один успех | `InMemoryTicketRepository.update` |
| Завершение требует непустой `resolution` | `Ticket.complete`, `TicketService.validateStatusChangeRequest` |
| Мастер сохраняется после завершения | `Ticket.complete` создаёт новую версию с тем же `technicianId` |
| Выдача только после `READY` | `Ticket.issue`, `canTransitionTo` |
| История доступна | удаления нет, `GET /tickets/{id}` работает в любом статусе |
| Пропуск, повтор, возврат назад - ошибка | `Ticket.canTransitionTo` + `InvalidTransitionException` (ошибка недопустимого перехода) |
| Просрочка строго после срока | `Ticket.isOverdue` |
| Просрочка только для `RECEIVED`/`IN_PROGRESS` | `Ticket.isOverdue` |
| Используются `Instant` и `Duration` | `Ticket`, `TicketService`, `SlaProperties` |

### 1.2. HTTP-контракт

| Требование | Где реализовано |
|---|---|
| `POST /tickets` | `TicketController.create` |
| 201, DTO (HTTP-представление заявки) и `Location` (ссылка на созданную заявку) | `ResponseEntity.created(...)` |
| `GET /tickets/{id}` | `TicketController.get` |
| 200 и все поля заявки | `TicketResponse`, `TicketMapper` |
| `GET /tickets` с фильтрами | `TicketController.list`, `TicketService.search` |
| Фильтры применяются совместно | проверки `status == null` и `priority == null` |
| Сортировка: `URGENT`, потом время, потом id | `TicketService.QUEUE_ORDER` |
| `PATCH /tickets/{id}/status` | `TicketController.changeStatus` |
| Для `IN_PROGRESS` нужен `technicianId` | `TicketService.validateStatusChangeRequest` |
| Для `READY` нужен `resolution` | `TicketService.validateStatusChangeRequest` |
| Для `ISSUED` доп. данные не нужны | `TicketService.changeStatus` |
| `GET /reports/workload` | `ReportController.workload` |
| `byStatus` (счётчики по статусам) по всем 4 статусам, включая нули | `WorkloadReportService.report` |
| `overdueCount` (количество просроченных заявок) | `WorkloadReportService.report` |
| Stream API (обработка коллекций) для агрегации | `Collectors.groupingBy` |
| Ошибки в `ProblemDetail` (стандартный формат ошибок Spring) с `code` | `GlobalExceptionHandler` |
| Порядок проверок при смене статуса | `TicketService.changeStatus` |

### 1.3. Spring, YAML и луковая архитектура

| Требование | Где реализовано |
|---|---|
| `@RestController` (REST-контроллер) | `web/*Controller` |
| Валидация HTTP DTO (объекта запроса) | `@Valid`, `@NotBlank`, `@NotNull` |
| Преобразование ошибок через `@RestControllerAdvice` (глобальный обработчик ошибок) | `GlobalExceptionHandler` |
| Отдельный `@Component` (Spring-бин) для маппинга заявки | `TicketMapper` |
| Сервисы создают, меняют статус, ищут, считают отчёт | `TicketService`, `WorkloadReportService` |
| Сервисы тестируются без Spring | `TicketServiceTest`, `WorkloadReportServiceTest` |
| Интерфейсы репозиториев во внутреннем слое | `application/TicketRepository`, `TechnicianRepository` |
| Реализации репозиториев во внешнем слое | `infrastructure/InMemory*Repository` |
| `@Configuration` (класс конфигурации) с `Clock` и сервисами | `AppConfig` |
| Внедрение через конструкторы и параметры `@Bean` (метод создания бина) | `AppConfig`, сервисы |
| `application.yml`: `48h` и `8h` | `src/main/resources/application.yml` |
| `@ConfigurationProperties` (привязка значений YAML) с `Duration` | `SlaProperties` |
| Проверка SLA (нормативного срока) при старте | `SlaProperties` compact constructor |
| Значения SLA передаются в сервис | `AppConfig.ticketService` |
| Зависимости направлены внутрь | структура пакетов |
| Правила переходов в одном месте | `Ticket.canTransitionTo` |
| Расчёт срока в одном месте | `Ticket.receive` |
| Атомарная проверка и обновление назначения | `computeIfPresent` (атомарное обновление) + повторная проверка в домене |
| Имена и комментарии на английском; русские только демо-имена | Java-файлы, `DemoDataConfig` |
| Override `urgent=4h` без пересборки | `application.yml`, `RepairDeskIntegrationTest` |
| Некорректный SLA останавливает запуск | `SlaProperties`, `InvalidSlaStartupTest` |

### 1.4. CSV-модуль

| Требование | Где реализовано |
|---|---|
| Выгрузка отчёта в CSV | `WorkloadCsvRenderer` |
| Заголовок и UTF-8 | `CSVFormat.DEFAULT`, `StandardCharsets.UTF_8` |
| Каталог из YAML | `repair.report.directory`, `ReportProperties` |
| Временный файл | `ReportPublisher.publish` |
| Атомарное перемещение в том же каталоге | `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)` |
| Ошибка при отсутствии atomic move (атомарного перемещения) | `AtomicMoveNotSupportedException` -> `ReportExportException` |
| Ошибка обновления не удаляет старый отчёт | старый файл заменяется только после успешной записи |
| Формат документирован | `README.md`, `defense.md` |

### 1.5. Автоматические тесты

| Требование | Где реализовано |
|---|---|
| Unit с фиксированным `Clock` | `TicketTest`, `TicketServiceTest` |
| Оба срока ремонта | `TicketTest`, `TicketServiceTest` |
| Просрочка ровно в срок и после | `TicketTest` |
| Полный цикл заявки | `TicketTest`, `TicketServiceTest` |
| Запрещённый переход | `TicketTest`, `TicketWebTest` |
| Сочетание фильтров | `TicketServiceTest` |
| Отчёт с нулями | `WorkloadReportServiceTest` |
| Web: 201/`Location`, 400/404/409 с `code` | `TicketWebTest` |
| Integration: HTTP-путь, override YAML, отказ SLA | `RepairDeskIntegrationTest`, `InvalidSlaStartupTest` |
| Concurrent: синхронный старт, timeout, один успех | `ConcurrentAssignmentTest` |
| CSV: успех и отказ | `CsvReportModuleTest`, `ReportPublisherTest` |

### 1.6. README

В `README.md` есть:

- сборка и запуск;
- тесты;
- демо-данные;
- HTTP-цепочка;
- пример отказа;
- override YAML;
- описание CSV-модуля;
- ошибки;
- архитектура.

---

## 2. Архитектура и структура

### 2.1. Слои

```text
web -> application -> domain
infrastructure -> application -> domain
```

- `domain` - модель и правила.
- `application` - сценарии и интерфейсы.
- `infrastructure` - хранение, конфигурация, CSV.
- `web` - HTTP, DTO (объекты передачи данных), ошибки.

`domain` и `application` не зависят от Spring, web и infrastructure.

Имена классов, методов и комментарии в Java-коде написаны на английском. Русские строки есть только в демо-именах мастеров (`Петров Иван`, `Соколов Михаил`).

### 2.2. Полное дерево main

```text
src/main/java/repairdesk
├── RepairDeskApplication.java
├── domain
│   ├── InvalidTicketDataException.java
│   ├── InvalidTransitionException.java
│   ├── Technician.java
│   ├── Ticket.java
│   ├── TicketPriority.java
│   └── TicketStatus.java
├── application
│   ├── InvalidRequestException.java
│   ├── PublishedReport.java
│   ├── ReportExportException.java
│   ├── ReportExporter.java
│   ├── TechnicianNotFoundException.java
│   ├── TechnicianRepository.java
│   ├── TechnicianService.java
│   ├── TicketNotFoundException.java
│   ├── TicketRepository.java
│   ├── TicketService.java
│   ├── WorkloadReport.java
│   └── WorkloadReportService.java
├── infrastructure
│   ├── InMemoryTechnicianRepository.java
│   ├── InMemoryTicketRepository.java
│   ├── config
│   │   ├── AppConfig.java
│   │   ├── ReportProperties.java
│   │   └── SlaProperties.java
│   ├── csv
│   │   ├── ReportPublisher.java
│   │   ├── WorkloadCsvRenderer.java
│   │   └── WorkloadReportExporter.java
│   └── demo
│       └── DemoDataConfig.java
└── web
    ├── ReportController.java
    ├── TechnicianController.java
    ├── TicketController.java
    ├── TicketMapper.java
    ├── dto
    │   ├── ChangeStatusRequest.java
    │   ├── CreateTicketRequest.java
    │   ├── ExportReportResponse.java
    │   ├── TechnicianResponse.java
    │   ├── TicketResponse.java
    │   └── WorkloadReportResponse.java
    └── error
        └── GlobalExceptionHandler.java
```

### 2.3. Ресурсы

```text
src/main/resources
├── application.yml
└── static
    └── index.html
```

`index.html` - дополнительная демо-страница. На обязательный API она не влияет.

---

## 3. Разбор файлов по коду

### 3.1. Точка входа

### `RepairDeskApplication.java`

Роль: запуск Spring Boot.

Что делает:

- `@SpringBootApplication` включает автоконфигурацию и сканирование компонентов;
- `@ConfigurationPropertiesScan` находит `SlaProperties` и `ReportProperties`;
- `main` запускает приложение.

Если спросят: «Где стартует приложение?» - этот файл.

### 3.2. Домен

### `domain/Ticket.java`

Главный файл проекта.

`Ticket` - это `record`, то есть неизменяемая заявка. Любое изменение статуса создаёт новый объект.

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

Ключевые методы:

- `receive(...)` - создаёт заявку;
- `assignTo(...)` - назначает мастера;
- `complete(...)` - завершает ремонт;
- `issue()` - выдаёт устройство;
- `canTransitionTo(...)` - таблица переходов;
- `isOverdue(...)` - просрочка;
- `requireTransitionTo(...)` - бросает ошибку при недопустимом переходе.

Что делает `receive`:

1. проверяет `deviceName`;
2. проверяет `issueDescription`;
3. проверяет `receivedAt`, `normalSla`, `urgentSla`;
4. если приоритет `null`, ставит `NORMAL`;
5. выбирает SLA (нормативный срок ремонта);
6. считает `repairDeadline = receivedAt + sla`;
7. создаёт заявку в статусе `RECEIVED`.

Правило переходов:

```java
public boolean canTransitionTo(TicketStatus targetStatus) {
    return switch (status) {
        case RECEIVED -> targetStatus == TicketStatus.IN_PROGRESS;
        case IN_PROGRESS -> targetStatus == TicketStatus.READY;
        case READY -> targetStatus == TicketStatus.ISSUED;
        case ISSUED -> false;
    };
}
```

Это единственное место, где описана таблица переходов.

Методы перехода:

- `assignTo` вызывает `requireTransitionTo(IN_PROGRESS)`;
- `complete` вызывает `requireTransitionTo(READY)`;
- `issue` вызывает `requireTransitionTo(ISSUED)`.

Поэтому правило не дублируется.

Просрочка:

```java
public boolean isOverdue(Instant now) {
    return (status == RECEIVED || status == IN_PROGRESS)
            && now.isAfter(repairDeadline);
}
```

Важно:

- `now.isAfter` - строго после срока;
- `READY` и `ISSUED` не считаются просроченными.

### `domain/Technician.java`

Мастер:

- `id`;
- `name`.

Имя не может быть пустым, пробелы обрезаются.

### `domain/TicketPriority.java`

```text
URGENT
NORMAL
```

### `domain/TicketStatus.java`

```text
RECEIVED
IN_PROGRESS
READY
ISSUED
```

### `domain/InvalidTicketDataException.java`

Ошибка некорректных данных заявки. В HTTP превращается в `400 INVALID_REQUEST`.

### `domain/InvalidTransitionException.java`

Ошибка недопустимого перехода. В HTTP превращается в `409 INVALID_TRANSITION`.

### 3.3. Application

### `application/TicketRepository.java`

Интерфейс хранения заявок:

- `save`;
- `findById`;
- `findAll`;
- `update`.

Интерфейс находится внутри, реализация - снаружи.

### `application/TechnicianRepository.java`

Интерфейс хранения мастеров:

- `save`;
- `findById`;
- `findAll`.

### `application/TicketService.java`

Главный сервис.

Методы:

- `create`;
- `find`;
- `search`;
- `changeStatus`.

`create`:

```text
Clock.instant()
-> Ticket.receive(...)
-> TicketRepository.save(...)
```

`find`:

```text
TicketRepository.findById(...)
-> или TicketNotFoundException
```

`search`:

```text
findAll()
-> filter status
-> filter priority
-> sort QUEUE_ORDER
```

Сортировка:

1. `URGENT` раньше `NORMAL`;
2. `receivedAt` раньше;
3. `id` по возрастанию.

`changeStatus` - самый важный сценарий.

Порядок:

1. `validateStatusChangeRequest(...)` - проверяет, что в запросе есть нужные поля;
2. `find(id)` - ищет заявку по id;
3. `canTransitionTo(targetStatus)` - проверяет, допустим ли переход;
4. если `IN_PROGRESS`, проверить мастера - существует ли такой мастер;
5. `tickets.update(...)` - атомарно сохраняет новую версию заявки.

Внутри update:

```text
IN_PROGRESS -> current.assignTo(technicianId)
READY       -> current.complete(resolution)
ISSUED      -> current.issue()
```

Почему проверка есть и в сервисе, и в домене:

- в сервисе - чтобы соблюсти порядок проверок;
- в домене - чтобы защитить инвариант при конкурентном изменении.

### `application/WorkloadReportService.java`

Строит отчёт.

Делает:

1. `tickets.findAll()` - получает все заявки из репозитория;
2. `clock.instant()` - получает текущий момент времени для проверки просрочки;
3. группирует заявки по статусу через Stream API (обработку коллекций) - считает количество заявок в каждом статусе;
4. добавляет нулевые статусы (статусы без заявок, которые выводятся с count 0) - чтобы в отчёте всегда были все 4 статуса;
5. считает просроченные заявки - те, у которых срок уже прошёл;
6. возвращает `WorkloadReport` - готовый контейнер результата.

Ключевой момент: `byStatus` всегда содержит все 4 статуса.

### `application/WorkloadReport.java`

`WorkloadReport` - это простой контейнер результата отчёта. Он ничего не считает.

`record`:

- `Map<TicketStatus, Long> byStatus` - сколько заявок в каждом статусе;
- `long overdueCount` - сколько заявок просрочено.

Кто использует:

- `WorkloadReportService` создаёт этот объект;
- `ReportController` превращает его в JSON;
- `WorkloadCsvRenderer` берёт из него данные для CSV.

Пример:

```text
byStatus: { RECEIVED=1, IN_PROGRESS=2, READY=0, ISSUED=3 }
overdueCount: 1
```

### `application/TechnicianService.java`

Возвращает мастеров, сортирует по имени и id.

### `application/ReportExporter.java`

Прикладной интерфейс:

```java
PublishedReport export();
```

Нужен, чтобы web не зависел от infrastructure.

### `application/PublishedReport.java`

`PublishedReport` - результат публикации CSV-файла.

`record`:

- `Path file` - путь к опубликованному CSV;
- `Instant publishedAt` - когда файл был опубликован.

Его создаёт `WorkloadReportExporter`, а `ReportController` отдаёт эти данные в HTTP-ответе.

### `application/ReportExportException.java`

Ошибка CSV-модуля. В HTTP превращается в `500 REPORT_EXPORT_FAILED`.

### `application/InvalidRequestException.java`

Ошибка запроса. В HTTP превращается в `400 INVALID_REQUEST`.

### `application/TicketNotFoundException.java`

Заявка не найдена. В HTTP - `404 TICKET_NOT_FOUND`.

### `application/TechnicianNotFoundException.java`

Мастер не найден. В HTTP - `404 TECHNICIAN_NOT_FOUND`.

### 3.4. Infrastructure

### `infrastructure/InMemoryTicketRepository.java`

Хранит заявки в `ConcurrentHashMap` (потокобезопасной Map).

Важный метод:

```java
public Optional<Ticket> update(UUID id, UnaryOperator<Ticket> change) {
    return Optional.ofNullable(
        tickets.computeIfPresent(id, (key, current) -> change.apply(current))
    );
}
```

Именно `computeIfPresent` (атомарная операция Map) даёт атомарность.

### `infrastructure/InMemoryTechnicianRepository.java`

Хранит мастеров в `ConcurrentHashMap` (потокобезопасной Map).

### `infrastructure/config/AppConfig.java`

Создаёт бины:

- `Clock`;
- `TicketService`;
- `WorkloadReportService`;
- `TechnicianService`.

Сюда передаются `SlaProperties` и репозитории.

### `infrastructure/config/SlaProperties.java`

`@ConfigurationProperties(prefix = "repair.sla")`.

Поля имеют тип `Duration`.

Проверяет:

- `normal` задан;
- `urgent` задан;
- оба положительные;
- `urgent < normal`.

Если проверка не прошла - приложение не стартует.

### `infrastructure/config/ReportProperties.java`

`@ConfigurationProperties(prefix = "repair.report")`.

Проверяет, что `directory` задан.

### `infrastructure/demo/DemoDataConfig.java`

`ApplicationRunner`, выполняется после старта контекста.

Создаёт:

- `Петров Иван`;
- `Соколов Михаил`;
- 4 заявки в разных статусах.

Демо можно отключить:

```text
repair.demo.enabled=false
```

### `infrastructure/csv/WorkloadReportExporter.java`

Реализует `ReportExporter`.

Порядок:

1. получить отчёт;
2. отрендерить CSV;
3. опубликовать файл;
4. вернуть `PublishedReport`.

### `infrastructure/csv/WorkloadCsvRenderer.java`

Пишет CSV в UTF-8.

Формат:

```csv
status,count
RECEIVED,1
IN_PROGRESS,1
READY,1
ISSUED,1
OVERDUE,0
```

Порядок статусов задаётся через `TicketStatus.values()`.

### `infrastructure/csv/ReportPublisher.java`

Публикует CSV:

1. создаёт каталог;
2. создаёт временный файл;
3. пишет данные;
4. делает атомарное перемещение;
5. при ошибке удаляет временный файл.

Если atomic move не поддерживается:

```text
AtomicMoveNotSupportedException
-> ReportExportException
-> 500 REPORT_EXPORT_FAILED
```

Старый отчёт при ошибке не удаляется.

### 3.5. Web

### `web/TicketController.java`

Эндпоинты:

- `POST /tickets`;
- `GET /tickets/{id}`;
- `GET /tickets`;
- `PATCH /tickets/{id}/status`.

Контроллер:

- принимает DTO;
- валидирует через `@Valid`;
- вызывает сервис;
- возвращает DTO.

### `web/TicketMapper.java`

`@Component`, который превращает `Ticket` в `TicketResponse`.

Используется для создания, чтения и смены статуса.

### `web/TechnicianController.java`

`GET /technicians`.

### `web/ReportController.java`

- `GET /reports/workload`;
- `POST /reports/workload/export`.

Зависит от `ReportExporter`, а не от CSV-классов.

### `web/dto/CreateTicketRequest.java`

Поля:

- `deviceName` - `@NotBlank` (строка не пустая и не из пробелов);
- `issueDescription` - `@NotBlank` (строка не пустая и не из пробелов);
- `priority` - необязательный.

### `web/dto/ChangeStatusRequest.java`

Поля:

- `status` - `@NotNull` (обязательное поле);
- `technicianId`;
- `resolution`.

Условные проверки делает сервис.

### `web/dto/TicketResponse.java`

Все поля заявки, включая дедлайн.

### `web/dto/TechnicianResponse.java`

`id` и `name`.

### `web/dto/WorkloadReportResponse.java`

HTTP-версия `WorkloadReport`:

- `byStatus` - счётчики по статусам;
- `overdueCount` - количество просроченных заявок.

### `web/dto/ExportReportResponse.java`

HTTP-ответ после экспорта CSV:

- `file` - путь к файлу;
- `publishedAt` - время публикации.

### `web/error/GlobalExceptionHandler.java`

`@RestControllerAdvice`.

Превращает исключения в `ProblemDetail` с полем `code`.

### 3.6. Ресурсы

### `src/main/resources/application.yml`

Конфигурация SLA, каталога отчёта и демо-данных.

### `src/main/resources/static/index.html`

Дополнительная демо-страница. Spring Boot отдаёт её на `/`.
Страница вызывает те же REST-эндпоинты через `fetch`.
На обязательный API она не влияет.

---

## 4. Все пути обработки запросов

### 4.1. `POST /tickets`

Пример тела:

```json
{
  "deviceName": "MacBook Pro 14",
  "issueDescription": "Does not turn on",
  "priority": "URGENT"
}
```

Путь:

```text
TicketController.create
-> @Valid CreateTicketRequest - проверяем обязательные поля
-> TicketService.create - запускаем сценарий создания
-> Clock.instant - получаем текущее время
-> Ticket.receive - создаём заявку и считаем дедлайн
-> TicketRepository.save - сохраняем заявку
-> TicketMapper.toResponse - превращаем Ticket в DTO
-> 201 Created + Location
```

Что происходит:

- Bean Validation проверяет обязательные поля;
- `priority` по умолчанию `NORMAL`;
- `receivedAt` берётся из `Clock`;
- `repairDeadline` считается по SLA;
- создаётся `RECEIVED`;
- возвращается `201` и `Location: /tickets/{id}`.

### 4.2. `GET /tickets/{id}`

Путь:

```text
TicketController.get
-> TicketService.find - ищет заявку
-> TicketRepository.findById - берёт заявку из хранилища
-> TicketMapper.toResponse - делает DTO
-> 200
```

Если заявки нет:

```text
TicketNotFoundException
-> 404 TICKET_NOT_FOUND
```

### 4.3. `GET /tickets?status=...&priority=...`

Путь:

```text
TicketController.list
-> TicketService.search - применяет фильтры
-> TicketRepository.findAll - берёт все заявки
-> фильтры - оставляет подходящие
-> сортировка - URGENT, время, id
-> TicketMapper.toResponse - делает DTO
-> 200
```

Сортировка:

1. `URGENT` раньше `NORMAL`;
2. `receivedAt` от раннего к позднему;
3. `id` по возрастанию.

### 4.4. `PATCH /tickets/{id}/status`

Пример назначения:

```json
{
  "status": "IN_PROGRESS",
  "technicianId": "uuid-мастера"
}
```

Пример завершения:

```json
{
  "status": "READY",
  "resolution": "Replaced screen"
}
```

Пример выдачи:

```json
{
  "status": "ISSUED"
}
```

Путь:

```text
TicketController.changeStatus
-> @Valid ChangeStatusRequest - проверяем поля запроса
-> TicketService.changeStatus - запускаем сценарий
-> validateStatusChangeRequest - проверяем условные поля
-> find - ищем заявку
-> canTransitionTo - проверяем переход
-> проверка мастера - если нужен IN_PROGRESS
-> tickets.update - атомарно обновляем
-> assignTo/complete/issue - создаём новую версию заявки
-> TicketMapper.toResponse - делает DTO
-> 200
```

Ошибки:

- нет `technicianId` для `IN_PROGRESS` - `400`;
- нет `resolution` для `READY` - `400`;
- неизвестная заявка - `404`;
- неизвестный мастер - `404`;
- недопустимый переход - `409`.

### 4.5. `GET /technicians`

```text
TechnicianController.list
-> TechnicianService.findAll - получает мастеров
-> TechnicianRepository.findAll - берёт их из хранилища
-> сортировка - по имени и id
-> 200
```

### 4.6. `GET /reports/workload`

```text
ReportController.workload
-> WorkloadReportService.report - считает отчёт
-> TicketRepository.findAll - получает все заявки
-> Stream API groupingBy - считает заявки по статусам
-> добавить нулевые статусы (статусы без заявок с count 0)
-> посчитать overdueCount - считает просроченные
-> 200
```

Пример:

```json
{
  "byStatus": {
    "RECEIVED": 1,
    "IN_PROGRESS": 1,
    "READY": 1,
    "ISSUED": 1
  },
  "overdueCount": 0
}
```

### 4.7. `POST /reports/workload/export`

```text
ReportController.export
-> ReportExporter.export - запускает публикацию
-> WorkloadReportExporter.export - собирает CSV
-> WorkloadReportService.report - считает данные
-> WorkloadCsvRenderer.render - формирует CSV
-> ReportPublisher.publish - пишет файл атомарно
-> 200 + file + publishedAt
```

Файл:

```text
reports/workload-report.csv
```

### 4.8. Ошибки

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

### 4.9. Старт приложения

```text
RepairDeskApplication.main
-> Spring Boot context - поднимает приложение
-> @ConfigurationPropertiesScan - находит свойства
-> SlaProperties / ReportProperties - читают YAML
-> проверка конфигурации - плохой SLA останавливает старт
-> AppConfig: Clock + сервисы - создаёт бины
-> DemoDataConfig: мастера и заявки - создаёт демо-данные
-> Tomcat на 8080 - принимает HTTP
```

---

## 5. Конкурентность

Задача: два запроса одновременно назначают разных мастеров.

Пошагово:

1. оба запроса проходят валидацию;
2. оба находят заявку в `RECEIVED`;
3. оба видят, что переход в `IN_PROGRESS` допустим;
4. оба проверяют мастера;
5. оба вызывают `tickets.update`;
6. `computeIfPresent` выполняет обновления атомарно;
7. первый применяет `assignTo` и сохраняет мастера;
8. второй видит уже `IN_PROGRESS`;
9. `requireTransitionTo` бросает `InvalidTransitionException`;
10. второй получает `409 INVALID_TRANSITION`.

Итог:

- ровно один `200`;
- один `409`;
- в заявке остаётся мастер победителя.

Это проверяет `ConcurrentAssignmentTest`.

---

## 6. CSV-модуль

Почему модуль выбран:

- не требует внешней БД;
- не требует отдельного локального сервиса;
- проверяется тем же `mvn verify`;
- хорошо показывает работу с файлами и ошибками.

Как работает:

1. `WorkloadReportService` строит отчёт - считает статусы и просрочку;
2. `WorkloadCsvRenderer` пишет CSV в память - формирует текст файла;
3. `ReportPublisher` создаёт временный файл - чтобы не испортить старый отчёт;
4. временный файл атомарно заменяет `workload-report.csv` - читатель видит либо старый, либо новый файл;
5. при ошибке старый файл остаётся - данные не теряются.

Почему атомарно:

- читатель не увидит наполовину записанный файл;
- при ошибке не потеряется старый отчёт.

---

## 7. Тесты

Всего 40 тестов.

### 7.1. `domain/TicketTest.java`

Проверяет:

- дедлайн `NORMAL` - 48 часов;
- дедлайн `URGENT` - 8 часов;
- обязательные поля;
- просрочку ровно в срок и после;
- просрочку только для `RECEIVED`/`IN_PROGRESS`;
- полный жизненный цикл;
- запрещённые переходы;
- таблицу переходов.

### 7.2. `application/TicketServiceTest.java`

Проверяет:

- создание через `Clock`;
- полный цикл;
- валидацию до поиска заявки;
- проверку перехода до поиска мастера;
- `TechnicianNotFoundException`;
- фильтры;
- сортировку.

Без Spring: `FakeTicketRepository`, `FakeTechnicianRepository`.

### 7.3. `application/WorkloadReportServiceTest.java`

Проверяет:

- отчёт с нулями;
- все 4 статуса;
- просрочку только для активных;
- `overdueCount`.

Без Spring: `FakeTicketRepository`.

### 7.4. `web/TicketWebTest.java`

Проверяет:

- `201` и `Location`;
- `priority=NORMAL` по умолчанию;
- успешную смену статуса;
- `400` для битого JSON, пустого поля, неизвестного enum;
- `404` для неизвестной заявки и мастера;
- `409` для недопустимого перехода;
- поле `code`.

### 7.5. `web/TechnicianWebTest.java`

Проверяет `GET /technicians`.

### 7.6. `integration/RepairDeskIntegrationTest.java`

Проверяет:

- HTTP-путь до репозитория;
- override `urgent=4h`;
- нормальный срок 48 часов;
- сохранение техника и решения.

### 7.7. `concurrency/ConcurrentAssignmentTest.java`

Проверяет:

- два одновременных назначения;
- ровно один `200`;
- второй `409`;
- мастера победителя.

Использует `CountDownLatch` и timeout.

### 7.8. `infrastructure/csv/CsvReportModuleTest.java`

Проверяет:

- CSV создаётся;
- UTF-8;
- заголовок и статусы;
- ошибка публикации - `500`;
- старый отчёт не теряется.

### 7.9. `infrastructure/csv/ReportPublisherTest.java`

Проверяет:

- публикацию;
- замену;
- отсутствие временных файлов;
- сохранение старого отчёта при ошибке.

### 7.10. `infrastructure/csv/WorkloadCsvRendererTest.java`

Проверяет точный CSV:

- `status,count`;
- порядок статусов;
- `OVERDUE`.

### 7.11. `integration/InvalidSlaStartupTest.java`

Проверяет, что некорректный SLA останавливает запуск.

### 7.12. `infrastructure/config/SlaPropertiesTest.java`

Проверяет:

- привязку `48h/8h`;
- отсутствие значения;
- `urgent < normal`;
- положительные длительности.

### 7.13. Вспомогательные файлы

- `support/ApiClient.java` - HTTP-клиент для тестов;
- `support/FakeTicketRepository.java` - fake-репозиторий без Spring.

---

## 8. Что отвечать на защите

### 8.1. Короткий ответ

RepairDesk - Spring Boot REST-сервис мастерской. Заявка создаётся с приоритетом и сроком, назначается мастер, проходит статусы, выдаётся клиенту. Есть очередь, загруженность, просрочка и CSV. Архитектура разделена на domain/application/infrastructure/web.

### 8.2. Путь запроса

```text
HTTP -> Controller -> Service -> Repository -> Domain
```

Обратно:

```text
Domain -> Service -> Mapper/DTO -> Controller -> HTTP
```

### 8.3. Где что искать

| Вопрос | Ответ |
|---|---|
| Правила переходов | `Ticket.canTransitionTo` |
| Расчёт срока | `Ticket.receive` |
| Время | `Clock` (источник времени) из `AppConfig` |
| SLA (срок ремонта) | `SlaProperties` |
| YAML | `application.yml` |
| Атомарность | `ConcurrentHashMap.computeIfPresent` (атомарное обновление) |
| Ошибки | `GlobalExceptionHandler` (перевод ошибок в HTTP) |
| CSV | `infrastructure/csv` |
| Интерфейсы репозиториев | `application/*Repository` |
| Реализации репозиториев | `infrastructure/InMemory*Repository` |

### 8.4. Частые вопросы

**Почему `record`?**

Заявка неизменяемая, смена статуса создаёт новый объект.

**Почему `Clock`?**

Чтобы тестировать сроки и просрочку с фиксированным временем.

**Почему интерфейсы репозиториев в `application`?**

Чтобы не зависеть от инфраструктуры и тестировать сервисы с fake-репозиторием.

**Почему `ReportExporter`?**

Чтобы web не зависел от CSV-классов из infrastructure.

**Почему `computeIfPresent`?**

Это атомарная операция `ConcurrentHashMap`.

**Почему проверка перехода есть в сервисе и домене?**

Сервис задаёт порядок проверок, домен защищает инвариант при конкурентном изменении.

**Почему старый CSV не теряется?**

Сначала пишется временный файл, потом атомарно заменяет целевой.

**Почему нет БД?**

Базовая часть выбрана с хранением в памяти. PostgreSQL - отдельный модуль, который не выбирался.

---

## 9. Локальная правка на 5-10 минут

### 9.1. Алгоритм

1. Понять слой:
   - правило - `domain`;
   - сценарий - `application`;
   - HTTP - `web`;
   - хранение/CSV/конфиг - `infrastructure`.
2. Найти класс через поиск.
3. Сделать минимальную правку.
4. Обновить тест.
5. Запустить точечный тест.
6. Запустить `mvn clean verify`.
7. Объяснить diff.

### 9.2. Примеры

**Изменить обычный SLA**

- `application.yml`: `repair.sla.normal`;
- тесты: `SlaPropertiesTest`, `RepairDeskIntegrationTest`.

**Изменить сортировку**

- `TicketService.QUEUE_ORDER`;
- тест: `TicketServiceTest`.

**Добавить фильтр по мастеру**

- `TicketController.list`;
- `TicketService.search`;
- тесты: `TicketServiceTest`, `TicketWebTest`.

**Изменить имя CSV**

- `WorkloadReportExporter.FILE_NAME`;
- тест: `CsvReportModuleTest`.

**Изменить текст ошибки**

- `Ticket` или `TicketService`;
- тесты: `TicketTest`, `TicketWebTest`.

**Добавить поле в ответ**

- `Ticket`;
- `TicketResponse`;
- `TicketMapper`;
- тесты: `TicketWebTest`, `RepairDeskIntegrationTest`.

### 9.3. Шаблон ответа

```text
Я изменил <что> в <слое>, потому что <зачем>.
Логика находится в <класс>.
Проверка: <тест> / <HTTP-запрос>.
Результат: <код>, тесты проходят.
```

---

## 10. Демонстрация на паре

```bash
mvn clean verify
mvn spring-boot:run
```

Открыть:

```text
http://localhost:8080
```

Показать:

1. демо-заявки и мастеров;
2. создание заявки;
3. назначение мастера;
4. `READY`;
5. `ISSUED`;
6. новую заявку и сразу `ISSUED` - ошибка `409`;
7. загруженность;
8. CSV;
9. `reports/workload-report.csv`.

---

## 11. Мини-шпаргалка

| Если спросят | Отвечай |
|---|---|
| Где создаётся заявка? | `TicketService.create` -> `Ticket.receive` |
| Где проверяются переходы? | `Ticket.canTransitionTo` |
| Где считается дедлайн? | `Ticket.receive` |
| Где берётся время? | `Clock` |
| Где проверяется мастер? | `TicketService.changeStatus` |
| Где атомарность? | `InMemoryTicketRepository.update` |
| Где ошибки? | `GlobalExceptionHandler` |
| Где YAML? | `application.yml` -> `SlaProperties` |
| Где CSV? | `infrastructure/csv` |
| Где тесты? | `src/test/java` |
| Где демо? | `DemoDataConfig` |
| Где страница? | `static/index.html` |
| Где README? | `README.md` |
| Где подробный разбор? | `defense.md` |
