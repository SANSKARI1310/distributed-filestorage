package com.codex.filestorage.service;

import java.util.List;
public record MinioObjectPage 
(
    List<String> objectKeys,
    String nextStartAfter
){

}
