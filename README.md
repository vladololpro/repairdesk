# RepairDesk

Финальный проект по основам разработки на Java: сервис мастерской по ремонту устройств.

Приложение принимает заявки, назначает мастеров, ведёт статусы и сроки ремонта, показывает загруженность мастерской и выгружает отчёт в CSV.

## Стек

| Компонент | Версия / назначение |
|---|---|
| Java | 25, без preview-функций |
| Spring Boot | 4.2.0 |
| Сборка | Maven 3.9+ |
| Тесты | JUnit Jupiter, AssertJ, Spring Test |
| CSV | Apache Commons CSV 1.14.1 |

Версия Spring Boot зафиксирована в `pom.xml` через parent `spring-boot-starter-parent:4.2.0`.

## Зависимости

- `spring-boot-starter-webmvc` — REST-контроллеры, Jackson и встроенный Tomcat. В Spring Boot 4.2 это замена устаревшему `spring-boot-starter-web`.
- `spring-boot-starter-validation` — Bean Validation для HTTP DTO (`@NotBlank`, `@NotNull`).
- `commons-csv` — запись CSV с корректным экранированием и UTF-8. Версия задана явно, потому что библиотека не управляется Spring Boot BOM.
- `spring-boot-starter-test` — JUnit Jupiter, AssertJ и Spring Test.
- `spring-boot-webmvc-test` — поддержка тестов Spring MVC в Spring Boot 4.2.

## Быстрый старт

Проверьте, что используется JDK 25:

```bash
java -version
mvn -version
```

Если JDK 25 не выбран по умолчанию:

```bash
export JAVA_HOME="$HOME/.jdks/temurin-25"
export PATH="$JAVA_HOME/bin:$PATH"
```

Сборка, тесты и запуск:

```bash
mvn clean verify
mvn spring-boot:run
```

После запуска:

- приложение и демонстрационная страница: `http://localhost:8080`;
- jar: `target/repairdesk-0.0.1-SNAPSHOT.jar`.

Запуск собранного jar:

```bash
java -jar target/repairdesk-0.0.1-SNAPSHOT.jar
```

Если порт занят:

```bash
java -jar target/repairdesk-0.0.1-SNAPSHOT.jar --server.port=18080
```

## Демонстрационная страница

Для ручной проверки без Postman и `curl` откройте `http://localhost:8080`.

На странице доступны:

- создание заявки;
- выбор заявки из очереди;
- назначение мастера;
- завершение ремонта;
- выдача устройства;
- просмотр загруженности;
- выгрузка CSV;
- отображение ошибок API.

Страница использует тот же REST API, что и тесты, и не заменяет автоматические тесты.

## Демо-данные

При старте с `repair.demo.enabled=true` создаются:

- мастера: `Петров Иван`, `Соколов Михаил`;
- 4 заявки в статусах `RECEIVED`, `IN_PROGRESS`, `READY`, `ISSUED`;
- среди заявок есть срочная и доступная для назначения.

Список мастеров:

```bash
curl http://localhost:8080/technicians
```

Демо-данные отключаются так:

```bash
mvn spring-boot:run -Dspring-boot.run.arguments=--repair.demo.enabled=false
```

## HTTP API

| Метод | Путь | Назначение |
|---|---|---|
| `POST` | `/tickets` | Создать заявку |
| `GET` | `/tickets/{id}` | Получить заявку |
| `GET` | `/tickets?status=...&priority=...` | Список заявок с фильтрами |
| `PATCH` | `/tickets/{id}/status` | Сменить статус |
| `GET` | `/technicians` | Список мастеров |
| `GET` | `/reports/workload` | Загруженность мастерской |
| `POST` | `/reports/workload/export` | Выгрузить CSV-отчёт |

### Создание заявки

```bash
curl -i -X POST http://localhost:8080/tickets \
  -H 'Content-Type: application/json' \
  -d '{"deviceName":"MacBook Pro 14","issueDescription":"Does not turn on","priority":"URGENT"}'
```

Ответ:

- `201 Created`;
- заголовок `Location: /tickets/{id}`;
- DTO созданной заявки;
- `priority` по умолчанию — `NORMAL`.

### Чтение и фильтры

```bash
curl http://localhost:8080/tickets/{id}
curl 'http://localhost:8080/tickets?status=RECEIVED&priority=URGENT'
```

Фильтры применяются совместно. Сортировка:

1. `URGENT` перед `NORMAL`;
2. время приёма от раннего к позднему;
3. идентификатор по возрастанию.

### Смена статуса

Допустимая цепочка:

```text
RECEIVED -> IN_PROGRESS -> READY -> ISSUED
```

- `IN_PROGRESS` требует существующий `technicianId`;
- `READY` требует непустой `resolution`;
- `ISSUED` дополнительных данных не требует;
- пропуск шага, повтор перехода или возврат назад возвращают `409 INVALID_TRANSITION`.

Получить мастера:

```bash
curl http://localhost:8080/technicians
```

Назначение:

```bash
curl -X PATCH http://localhost:8080/tickets/{ticketId}/status \
  -H 'Content-Type: application/json' \
  -d '{"status":"IN_PROGRESS","technicianId":"{technicianId}"}'
```

Завершение ремонта:

```bash
curl -X PATCH http://localhost:8080/tickets/{ticketId}/status \
  -H 'Content-Type: application/json' \
  -d '{"status":"READY","resolution":"Replaced screen and tested touch"}'
```

Выдача:

```bash
curl -X PATCH http://localhost:8080/tickets/{ticketId}/status \
  -H 'Content-Type: application/json' \
  -d '{"status":"ISSUED"}'
```

### Пример отказа

Попытка выдать новую заявку, минуя ремонт:

```bash
curl -i -X PATCH http://localhost:8080/tickets/{ticketId}/status \
  -H 'Content-Type: application/json' \
  -d '{"status":"ISSUED"}'
```

Ответ:

```json
{
  "detail": "Ticket ... cannot move from RECEIVED to ISSUED",
  "status": 409,
  "title": "Conflict",
  "code": "INVALID_TRANSITION"
}
```

## Загруженность

```bash
curl http://localhost:8080/reports/workload
```

Пример ответа:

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

`byStatus` всегда содержит все четыре статуса, включая нулевые значения. Просроченными считаются заявки в статусах `RECEIVED` и `IN_PROGRESS`, у которых текущее время строго позже срока ремонта.

## CSV-модуль

Выбранный модуль — выгрузка отчёта о загрузке в CSV. Отдельный локальный сервис или Maven-профиль не требуется.

Выгрузка:

```bash
curl -X POST http://localhost:8080/reports/workload/export
```

Пример ответа:

```json
{
  "file": "/абсолютный/путь/reports/workload-report.csv",
  "publishedAt": "2026-12-13T09:00:00Z"
}
```

Каталог задаётся в YAML:

```yaml
repair:
  report:
    directory: ./reports
```

Формат файла: UTF-8, заголовок `status,count`, затем строки в порядке статусов и строка просрочки:

```csv
status,count
RECEIVED,1
IN_PROGRESS,1
READY,1
ISSUED,1
OVERDUE,0
```

Публикация отчёта:

1. каталог создаётся при необходимости;
2. CSV пишется во временный файл;
3. временный файл атомарно перемещается в `workload-report.csv`;
4. если атомарное перемещение не поддерживается или запись не удалась, возвращается `500 REPORT_EXPORT_FAILED`;
5. при ошибке обновления ранее опубликованный отчёт остаётся доступным.

## Конфигурация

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

При старте проверяется:

- оба срока заданы;
- оба срока положительны;
- срочный срок меньше обычного.

При некорректной комбинации приложение не запускается.

### Переопределение срока без пересборки

```bash
mvn spring-boot:run -Dspring-boot.run.arguments=--repair.sla.urgent=4h
```

Или для собранного jar:

```bash
java -jar target/repairdesk-0.0.1-SNAPSHOT.jar --repair.sla.urgent=4h
```

Новая срочная заявка получит срок 4 часа. Обычный срок останется 48 часов.

## Ошибки

Ошибки возвращаются в формате `ProblemDetail` с полем `code`:

| HTTP | code | Причина |
|---|---|---|
| `400` | `INVALID_REQUEST` | Некорректный JSON, пустое обязательное поле, неизвестное значение статуса или приоритета, отсутствующие данные для перехода |
| `404` | `TICKET_NOT_FOUND` | Заявка не найдена |
| `404` | `TECHNICIAN_NOT_FOUND` | Мастер не найден |
| `409` | `INVALID_TRANSITION` | Недопустимый переход статуса |
| `500` | `REPORT_EXPORT_FAILED` | Не удалось опубликовать CSV-отчёт |

Порядок проверки при смене статуса:

1. валидация запроса;
2. наличие заявки;
3. допустимость перехода;
4. существование мастера, если он требуется.

## Тесты

```bash
mvn test
mvn verify
```

`mvn verify` — основная команда проверки: собирает проект, запускает все тесты и создаёт исполняемый jar.

Текущий результат:

```text
Tests run: 40, Failures: 0, Errors: 0, Skipped: 0
```

Отдельный запуск CSV-модуля:

```bash
mvn -Dtest=CsvReportModuleTest test
```

| Уровень | Тесты | Что проверяется |
|---|---|---|
| Unit | `TicketTest`, `TicketServiceTest` | Дедлайны, просрочка, переходы, полный цикл, фильтры, порядок проверок |
| Unit | `WorkloadReportServiceTest` | Все статусы, нулевые значения, просрочка |
| Web | `TicketWebTest`, `TechnicianWebTest` | `201`/`Location`, смена статуса, `400`, `404`, `409`, список мастеров |
| Integration | `RepairDeskIntegrationTest` | HTTP-путь контроллер → сервис → репозиторий, override `urgent=4h` |
| Integration | `InvalidSlaStartupTest` | Отказ запуска при некорректном SLA |
| Config | `SlaPropertiesTest` | Валидация и привязка `repair.sla.*` |
| Concurrency | `ConcurrentAssignmentTest` | Ровно одно успешное назначение из двух одновременных |
| CSV | `CsvReportModuleTest`, `ReportPublisherTest`, `WorkloadCsvRendererTest` | UTF-8 CSV, атомарная публикация, сохранение старого отчёта |

## Архитектура

```text
src/main/java/repairdesk
├── domain            модель заявки, мастера, статусы, правила переходов
├── application       сервисы, интерфейсы репозиториев, DTO отчёта
├── infrastructure    in-memory репозитории, конфигурация, демо-данные, CSV
└── web               REST-контроллеры, DTO, маппинг, обработка ошибок

src/main/resources
├── application.yml
└── static/index.html  демонстрационная страница
```

Ключевые решения:

- заявка — неизменяемый `record`; смена состояния создаёт новую версию;
- правила переходов находятся в `Ticket.canTransitionTo`;
- расчёт срока ремонта выполняется в `Ticket.receive`;
- репозитории объявлены интерфейсами в `application`, реализации находятся в `infrastructure`;
- `Clock` внедряется через Spring, поэтому сроки и просрочка тестируются предсказуемо;
- `ReportController` зависит от прикладного интерфейса `ReportExporter`, CSV-реализация находится в `infrastructure`;
- `ConcurrentHashMap.computeIfPresent` обеспечивает атомарное обновление заявки: при одновременном назначении двух мастеров успешно ровно одно;
- отчёт агрегируется через Stream API.

## Ограничения

- Данные хранятся в памяти и сбрасываются при перезапуске.
- Внешняя база данных и аутентификация не входят в выбранный модуль.
- Реализован модуль CSV; HTTP-асинхронность, PostgreSQL и Spring Security не выбирались.

## Проверка на защите

Минимальный сценарий:

1. `mvn clean verify` — показать 40 успешных тестов.
2. `mvn spring-boot:run` — запустить приложение.
3. Открыть `http://localhost:8080`.
4. Создать заявку.
5. Назначить мастера.
6. Перевести заявку в `READY`.
7. Выдать заявку.
8. Создать новую заявку и сразу нажать «Выдать» — показать `409 INVALID_TRANSITION`.
9. Показать `GET /reports/workload`.
10. Выгрузить CSV и открыть `reports/workload-report.csv`.
