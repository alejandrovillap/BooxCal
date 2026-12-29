# BooxCal privacy policy

*Last updated: 29 December 2026*

BooxCal is an application for Onyx Boox e-ink tablets that brings
together calendar, reminders and handwritten notes and synchronises them with
the user's Google account. It is developed and published by Alejandro
([@alejandrovillap](https://github.com/alejandrovillap), "the developer") as a
personal project, with its source code open at <https://github.com/alejandrovillap/BooxCal>. It is a modified
version of Boox Calendar, by Álvaro Rubio Adán, who does not take part in this
one.

## What data the application uses

With the permission you grant when connecting your Google account, the
application reads and writes:

- **Google Calendar**: your calendars and their events (title, dates, location,
  description, alerts, colour).
- **Google Tasks**: your task lists and their tasks (title, notes, due date,
  status).
- **Google Drive, only the files the application itself creates**: a folder
  named "BooxCal" in your drive and the PDF files of your notes it
  stores there. The application cannot see the rest of your Drive. A PDF from
  another source only enters if you choose it with the "Import" button, and it
  is then copied to that folder.
- **Your e-mail address**, to show you which account is connected.

In addition, on the device, the application stores what you write in it:
handwritten notes, their transcription to text and the settings.

If you use page templates, Android asks you to grant access to all the files on
the device. The application only uses it to read the PDF files in the
`noteTemplate` folder. It is optional: without it everything else works.

## What they are used for

Exclusively for what the application does: showing you your calendar, your
reminders and your notes, letting you create and edit them, and keeping them
synchronised between the tablet and your Google account. Handwriting
recognition runs on the device itself, without sending the strokes to any
server.

## Where the data lives

All data lives in two places: on your device (in the application's private
storage, which other applications cannot read) and in your Google account.
**There is no developer server.** The application sends nothing to anyone but
Google, on your behalf and with your permission. There is no analytics, no
advertising, no usage logging and no tracking identifiers.

Communication with Google is encrypted (HTTPS). The access token for your
account is kept in the application's private storage on the device.

## Who it is shared with

Nobody. The developer has no access to your data or your account.

## How to revoke access and delete the data

- In the application: Settings → **Disconnect**. The token and the downloaded
  Google data are deleted; handwritten notes stay on the device until you
  uninstall the application.
- In your Google account: <https://myaccount.google.com/permissions> →
  BooxCal → **Remove access**.
- Uninstalling the application deletes everything it had on the device. What
  is in your Google account (events, tasks, the "BooxCal" folder in
  Drive) remains yours and you manage it from Google.

## Use of Google user data

BooxCal's use and transfer of information received from Google APIs
adheres to the
[Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy),
including the Limited Use requirements.

## Terms of use

The application is offered free of charge and as is, without warranty, under
the [MIT licence](https://github.com/alejandrovillap/BooxCal/blob/main/LICENSE).
You can stop using it at any time by uninstalling it.

## Changes to this policy

If it changes, this page and the date above will be updated. Changes that
affect which data is used will also be announced in the release notes.

## Contact

<https://github.com/alejandrovillap/BooxCal/issues>
