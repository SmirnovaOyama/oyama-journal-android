package uk.mahiro.journal.core

import uk.mahiro.journal.gen.CN_CONTROLLED

/* Substances controlled in mainland China (the site's lib/cnControlled.ts):
   in Chinese, their street names aren't listed, and their doses aren't shown
   unless the reader has ticked the disclaimer on a substance's page
   (Store.cnDoses), which Settings turns off again. */

fun cnControlled(id: String?): Boolean = id != null && id in CN_CONTROLLED

/** Whether this substance's doses are kept back: in Chinese, controlled, and the disclaimer not ticked. */
fun cnHidesDose(id: String?): Boolean = Words.isZh && cnControlled(id) && !Store.cnDoses
