package com.mrfilefixit.core.domain.biodata

/** Edits to the details the user adds themselves ([Biodata.extras]). */
object BiodataExtraEdits {
    /** Adds an empty detail of the user's own to [section], up to [Biodata.MAX_EXTRAS]. */
    fun add(biodata: Biodata, section: BiodataSection, id: String): Biodata =
        if (biodata.extras.size >= Biodata.MAX_EXTRAS || biodata.extras.any { it.id == id }) {
            biodata
        } else {
            biodata.copy(extras = biodata.extras + BiodataExtra(id, section))
        }

    fun update(biodata: Biodata, id: String, label: String, value: String): Biodata = biodata.copy(
        extras = biodata.extras.map {
            if (it.id == id) {
                it.copy(
                    label = BiodataEdits.clean(label, false, Biodata.MAX_LINE),
                    value = BiodataEdits.clean(value, true, Biodata.MAX_PARAGRAPH),
                )
            } else {
                it
            }
        },
    )

    fun remove(biodata: Biodata, id: String): Biodata = biodata.copy(
        extras = biodata.extras.filterNot { it.id == id },
    )
}
