import { Component, NgModule, OnInit } from '@angular/core';
import { BrowserModule } from '@angular/platform-browser';
import { HttpClientModule, HttpErrorResponse } from '@angular/common/http';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { platformBrowserDynamic } from '@angular/platform-browser-dynamic';
import { Subscription } from 'rxjs';
import { EntriesService, Entry } from './entries.service';

@Component({selector: 'tracker-app', templateUrl: './entries.html'})
export class EntriesComponent implements OnInit {
  machines = ['IMM-01', 'IMM-02', 'IMM-03'];
  // The filters choose which rows to show. The entry form below changes one row at a time.
  filters = this.fb.group({machineId: ['IMM-01'], shiftDate: ['2026-12-01']});
  form = this.fb.group({
    machineId: ['', Validators.required], shiftDate: ['', Validators.required],
    hour: [0, [Validators.required, Validators.min(0), Validators.max(23)]],
    producedQty: [0, [Validators.required, Validators.min(0)]], rejectedQty: [0, [Validators.required, Validators.min(0)]]
  });
  rows: Entry[] = [];
  // An empty ID means the operator is adding an entry. A saved ID means they are editing one.
  editing: string | null = null;
  error = '';
  busy = false;
  loading = false;
  private request?: Subscription;
  constructor(private fb: FormBuilder, private api: EntriesService) {}
  // Load the first day's entries. Selecting another machine or date clears the form and loads that selection.
  ngOnInit() {
    this.reset(); this.load();
    this.filters.valueChanges.subscribe(() => { this.reset(); this.load(); });
  }
  // Clear the entry form and keep the selected machine and date.
  reset() {
    this.editing = null;
    this.form.reset({...this.filters.value, hour: 0, producedQty: 0, rejectedQty: 0});
  }
  load() {
    // If the operator switches dates quickly, ignore the old request so the table shows the latest choice.
    this.request?.unsubscribe();
    this.error = ''; this.rows = []; this.loading = false;
    const {machineId, shiftDate} = this.filters.value;
    if (!shiftDate) return;
    this.loading = true;
    this.request = this.api.list(machineId, shiftDate).subscribe(rows => {
      this.rows = rows; this.loading = false;
    }, err => { this.loading = false; this.fail(err, 'GET'); });
  }
  // Fill the form with the selected row and remember its ID for saving.
  edit(row: Entry) { this.editing = row.entryId; this.form.patchValue(row); this.error = ''; }
  save() {
    if (this.busy || this.form.invalid) return;
    this.busy = true;
    const method = this.editing ? 'PUT' : 'POST';
    this.api.save(this.editing, this.form.value).subscribe(row => {
      this.busy = false;
      // Show the saved entry's machine and date. Updating the filters also refreshes the table.
      this.filters.patchValue({machineId: row.machineId, shiftDate: row.shiftDate});
    }, err => this.fail(err, method));
  }
  // Ask before deleting. After the server confirms, reload the table.
  remove(row: Entry) {
    if (!confirm('Delete the production entry for hour ' + row.hour + '?')) return;
    this.busy = true;
    this.api.remove(row.entryId).subscribe(() => { this.busy = false; this.reset(); this.load(); }, err => this.fail(err, 'DELETE'));
  }
  // Show the server's message if available and let the operator try again.
  private fail(err: HttpErrorResponse, method: string) {
    this.busy = false;
    const status = err.status === 0 ? 'No HTTP response' : 'HTTP ' + err.status;
    const message = err.error?.message || (err.status === 0
      ? 'Check that Angular and the Java server are running.'
      : 'Open the Network tab in your browser to inspect the response.');
    this.error = method + ' ' + (err.url || '/entries') + ' — ' + status + '. ' + message;
    console.warn(this.error);
  }
}
// Start the entries screen with the Angular tools it needs for forms and server requests.
@NgModule({declarations:[EntriesComponent],imports:[BrowserModule, HttpClientModule, ReactiveFormsModule],bootstrap:[EntriesComponent]})
export class AppModule {}
platformBrowserDynamic().bootstrapModule(AppModule).catch(console.error);
