package com.interviewlab.lab.docs;

/** One step of a breadcrumb: a page title and the page's address from the site root (never an absolute path). */
record Crumb(String title, String url) {}
