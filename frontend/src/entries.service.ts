import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';

// These are the five values the operator enters.
export interface Production {
  machineId: string;
  shiftDate: string;
  hour: number;
  producedQty: number;
  rejectedQty: number;
}
// The server adds an ID so we can find this entry again.
export interface Entry extends Production { entryId: string; }
@Injectable({ providedIn: 'root' })
export class EntriesService {
  // Angular forwards requests for /entries to Java. The address is in proxy.conf.json.
  private url = '/entries';
  constructor(private http: HttpClient) {}
  // Ask for the hours recorded for this machine on this date.
  list(machineId: string, date: string) { return this.http.get<Entry[]>(this.url, {params: {machineId, date}}); }
  // Use PUT to edit an entry with an ID. Use POST to create a new one.
  save(id: string | null, input: Production) {
    return id ? this.http.put<Entry>(this.url + '/' + id, input) : this.http.post<Entry>(this.url, input);
  }
  // Send the ID of the entry the operator wants to delete.
  remove(id: string) { return this.http.delete(this.url + '/' + id); }
}
