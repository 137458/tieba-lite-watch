package com.tiebalite.watch.network

import okhttp3.ResponseBody
import retrofit2.http.FieldMap
import retrofit2.http.FormUrlEncoded
import retrofit2.http.HeaderMap
import retrofit2.http.POST
import retrofit2.http.Url

internal interface RetrofitTiebaApi {
    @FormUrlEncoded
    @POST
    suspend fun postForm(
        @Url url: String,
        @FieldMap fields: Map<String, String>,
        @HeaderMap headers: Map<String, String>,
    ): ResponseBody
}
